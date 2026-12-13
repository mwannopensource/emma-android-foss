package com.wannlabs.emma.ar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.ui.theme.EmmaColors
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Emma Live Vision ("See what I see") glanceable HUD overlay.
 */
@Composable
fun ArEmmaVisionOverlay(
    state: ArPlatformUiState,
    onQuickPrompt: (String) -> Unit,
    onToggleContinuous: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = if (state.optics == ArDisplayOptics.FULL_COLOR_OLED) EmmaColors.Amber else state.optics.accentColor
    val quickPrompts = listOf(
        "What am I looking at?",
        "Read & summarize this",
        "Specs or price estimate?",
        "Any tips about this?"
    )

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp)
                .padding(bottom = 148.dp)
                .offset {
                    IntOffset(
                        (state.headPose.yawOffset * 12f).roundToInt(),
                        (state.headPose.pitchOffset * 8f).roundToInt()
                    )
                }
        ) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (state.continuousHandsFree) EmmaColors.Teal.copy(alpha = 0.24f) else Color(0xBA0F1218),
                        border = BorderStroke(1.dp, if (state.continuousHandsFree) EmmaColors.Teal else Color(0x44FFFFFF)),
                        onClick = onToggleContinuous
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Rounded.Loop,
                                contentDescription = null,
                                tint = if (state.continuousHandsFree) EmmaColors.Teal else Color.White,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (state.continuousHandsFree) "Hands-Free ON" else "Hands-Free",
                                color = if (state.continuousHandsFree) EmmaColors.Teal else Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
                items(quickPrompts) { prompt ->
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = Color(0xBA0F1218),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                        onClick = { onQuickPrompt(prompt) }
                    ) {
                        Text(
                            text = prompt,
                            color = Color.White,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0xD4101218),
                border = BorderStroke(1.2.dp, accent.copy(alpha = 0.72f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = accent, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "OLVIE LIVE VISION",
                            color = accent,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.height(5.dp))
                    Text(
                        text = state.visionAnswer.ifBlank {
                            "Point your camera at anything and tap SCAN or press the mic to ask Olvie hands-free."
                        },
                        color = Color(0xFFF3F4F6),
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        maxLines = 5,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Live AR OCR & Translation overlay with spatial callout pins and target language switcher.
 */
@Composable
fun ArOcrTranslateOverlay(
    state: ArPlatformUiState,
    onSelectLanguage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = if (state.optics == ArDisplayOptics.FULL_COLOR_OLED) EmmaColors.Teal else state.optics.accentColor
    val languages = listOf("English", "French", "Spanish", "Japanese", "Arabic", "German")
    val ocr = state.ocrResult

    Box(modifier = modifier.fillMaxSize()) {
        // Subtle OCR scanning guide frame
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width * 0.78f
            val h = size.height * 0.24f
            val left = (size.width - w) * 0.5f
            val top = size.height * 0.24f
            drawRect(
                color = accent.copy(alpha = 0.35f),
                topLeft = Offset(left, top),
                size = androidx.compose.ui.geometry.Size(w, h),
                style = Stroke(width = 1.4.dp.toPx())
            )
        }

        if (ocr != null && ocr.callouts.isNotEmpty()) {
            ArSpatialCalloutLayer(
                callouts = ocr.callouts,
                headPose = state.headPose,
                optics = state.optics
            )
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp)
                .padding(bottom = 148.dp)
        ) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(languages) { lang ->
                    val selected = state.ocrTargetLang.equals(lang, ignoreCase = true)
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) accent.copy(alpha = 0.26f) else Color(0xB80E1217),
                        border = BorderStroke(1.dp, if (selected) accent else Color(0x44FFFFFF)),
                        onClick = { onSelectLanguage(lang) }
                    ) {
                        Text(
                            text = "→ $lang",
                            color = if (selected) Color.White else Color(0xFFD1D5DB),
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xD40C1316),
                border = BorderStroke(1.2.dp, accent.copy(alpha = 0.78f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(
                        text = if (ocr != null) {
                            "${ocr.detectedLanguage.uppercase(Locale.US)} → ${ocr.targetLanguage.uppercase(Locale.US)} · ${ocr.callouts.size} PINS"
                        } else {
                            "LIVE OCR & TRANSLATE → ${state.ocrTargetLang.uppercase(Locale.US)}"
                        },
                        color = accent,
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = ocr?.summary ?: "Point at signs, menus, labels, or screens and tap SCAN to pin AR translations.",
                        color = Color(0xFFF3F4F6),
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Declarative Custom Lens runtime renderer.
 * Renders any community starter lens (T.A.C.S., A.E.G.I.S., Card Forge, NutriScan) or user-built Olvie lens!
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArCustomLensOverlay(
    lens: CustomLensManifest,
    state: ArPlatformUiState,
    modifier: Modifier = Modifier
) {
    val accent = if (state.optics == ArDisplayOptics.FULL_COLOR_OLED) {
        parseHexColorOrDefault(lens.accentHex)
    } else {
        state.optics.accentColor
    }
    val res = state.customLensResult

    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width * 0.5f + state.headPose.yawOffset * 22f
            val cy = size.height * 0.42f + state.headPose.pitchOffset * 22f
            val r = minOf(size.width, size.height) * 0.18f
            drawCircle(
                color = accent.copy(alpha = 0.65f),
                radius = r,
                center = Offset(cx, cy),
                style = Stroke(width = 2.dp.toPx())
            )
            drawCircle(
                color = accent.copy(alpha = 0.25f),
                radius = r * 1.24f,
                center = Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx())
            )
        }

        if (res != null && res.callouts.isNotEmpty()) {
            ArSpatialCalloutLayer(
                callouts = res.callouts,
                headPose = state.headPose,
                optics = state.optics
            )
        }

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = Color(0xD80D1119),
            border = BorderStroke(1.3.dp, accent.copy(alpha = 0.82f)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp)
                .padding(bottom = 148.dp)
                .fillMaxWidth()
                .offset {
                    IntOffset(
                        (state.headPose.yawOffset * 12f).roundToInt(),
                        (state.headPose.pitchOffset * 8f).roundToInt()
                    )
                }
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${lens.iconGlyph} ${lens.name.uppercase(Locale.US)}",
                            color = accent,
                            fontSize = 10.5.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = res?.title ?: lens.tagline,
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = accent.copy(alpha = 0.18f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.7f))
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            horizontalAlignment = Alignment.End
                        ) {
                            Text(
                                text = res?.primaryMetricLabel ?: lens.metricLabel,
                                color = accent,
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = res?.primaryMetricValue ?: "READY",
                                color = Color.White,
                                fontSize = 14.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }

                Spacer(Modifier.height(6.dp))
                Text(
                    text = res?.subtitle ?: "Tap SCAN or press the mic to run ${lens.name} on what you see.",
                    color = Color(0xFFE5E7EB),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )

                if (res != null && res.badges.isNotEmpty()) {
                    Spacer(Modifier.height(7.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        res.badges.forEach { badge ->
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = accent.copy(alpha = 0.16f),
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = badge,
                                    color = Color.White,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
