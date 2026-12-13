package com.wannlabs.emma.ar

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.roundToInt

/**
 * MonsterDex AR scanner HUD with laser scan sweep, elemental type pills,
 * animated HP/ATK/DEF/SPD stat bars, and one-tap "Catch & Save" collection registration.
 */
@Composable
fun ArPokedexOverlay(
    state: ArPlatformUiState,
    onCatchEntry: () -> Unit,
    onOpenDexCollection: () -> Unit,
    modifier: Modifier = Modifier
) {
    val entry = state.pokedexEntry
    val accent = if (state.optics == ArDisplayOptics.FULL_COLOR_OLED) Color(0xFFFF5A5F) else state.optics.accentColor
    val beamColor = if (state.optics == ArDisplayOptics.FULL_COLOR_OLED) Color(0xFF38BDF8) else state.optics.accentColor

    val infinite = rememberInfiniteTransition(label = "dex_scan")
    val sweep by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Reverse),
        label = "dex_sweep"
    )

    Box(modifier = modifier.fillMaxSize()) {
        // PokéDex viewfinder brackets + active laser scan beam
        Canvas(modifier = Modifier.fillMaxSize()) {
            val boxW = size.width * 0.68f
            val boxH = size.height * 0.30f
            val left = (size.width - boxW) * 0.5f + state.headPose.yawOffset * 20f
            val top = size.height * 0.20f + state.headPose.pitchOffset * 20f
            val corner = 24.dp.toPx()
            val stroke = 3.dp.toPx()

            val corners = listOf(
                Offset(left, top) to Pair(Offset(corner, 0f), Offset(0f, corner)),
                Offset(left + boxW, top) to Pair(Offset(-corner, 0f), Offset(0f, corner)),
                Offset(left, top + boxH) to Pair(Offset(corner, 0f), Offset(0f, -corner)),
                Offset(left + boxW, top + boxH) to Pair(Offset(-corner, 0f), Offset(0f, -corner))
            )
            corners.forEach { (pt, dirs) ->
                drawLine(accent, pt, pt + dirs.first, strokeWidth = stroke)
                drawLine(accent, pt, pt + dirs.second, strokeWidth = stroke)
            }

            if (state.isScanning) {
                val beamY = top + boxH * sweep
                drawLine(
                    color = beamColor.copy(alpha = 0.85f),
                    start = Offset(left + 8.dp.toPx(), beamY),
                    end = Offset(left + boxW - 8.dp.toPx(), beamY),
                    strokeWidth = 2.5.dp.toPx()
                )
            }
        }

        // Caught PokéDex counter pill
        Surface(
            shape = RoundedCornerShape(999.dp),
            color = Color(0xCC141118),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.7f)),
            onClick = onOpenDexCollection,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 102.dp, end = 14.dp)
        ) {
            Text(
                text = "DEX: ${state.caughtPokedex.size} CAUGHT",
                color = Color.White,
                fontSize = 10.5.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }

        // Glanceable PokéDex Entry Card
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 16.dp)
                .padding(bottom = 148.dp)
                .offset {
                    IntOffset(
                        (state.headPose.yawOffset * 14f).roundToInt(),
                        (state.headPose.pitchOffset * 10f).roundToInt()
                    )
                }
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0xD811131B),
                border = BorderStroke(1.3.dp, accent.copy(alpha = 0.82f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (entry == null) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "MONSTERDEX AR READY",
                            color = accent,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Point at a pet, trading card, gadget, or friend and tap SCAN to generate stats, elemental typing, and catch it to your Dex.",
                            color = Color(0xFFE5E7EB),
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp
                        )
                    }
                } else {
                    val alreadyCaught = state.caughtPokedex.any { it.id == entry.id }
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "#%04d · %s".format(Locale.US, entry.dexNumber, entry.rarity.uppercase(Locale.US)),
                                    color = accent,
                                    fontSize = 10.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = entry.name,
                                    color = Color.White,
                                    fontSize = 19.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${entry.species} · ${entry.heightCm}cm · ${"%.1f".format(Locale.US, entry.weightKg)}kg",
                                    color = Color(0xFFB6AEA5),
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                entry.types.forEach { t ->
                                    val c = elementalTypeColor(t)
                                    Surface(
                                        shape = RoundedCornerShape(999.dp),
                                        color = c.copy(alpha = 0.24f),
                                        border = BorderStroke(1.dp, c)
                                    ) {
                                        Text(
                                            text = t.uppercase(Locale.US),
                                            color = Color.White,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StatMiniBar("HP", entry.hp, Color(0xFF4ADE80), Modifier.weight(1f))
                            StatMiniBar("ATK", entry.atk, Color(0xFFF97316), Modifier.weight(1f))
                            StatMiniBar("DEF", entry.def, Color(0xFF38BDF8), Modifier.weight(1f))
                            StatMiniBar("SPD", entry.spd, Color(0xFFFACC15), Modifier.weight(1f))
                        }

                        Spacer(Modifier.height(7.dp))
                        Text(
                            text = entry.entryText,
                            color = Color(0xFFE5E7EB),
                            fontSize = 11.5.sp,
                            lineHeight = 15.5.sp,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Ability: ${entry.ability} · Weak: ${entry.weakness}",
                                color = Color(0xFF9CA3AF),
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Button(
                                onClick = onCatchEntry,
                                enabled = !alreadyCaught,
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (alreadyCaught) Color(0xFF22C55E) else accent,
                                    contentColor = Color.White
                                )
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(Color.White)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (alreadyCaught) "CAUGHT" else "CATCH",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatMiniBar(label: String, value: Int, color: Color, modifier: Modifier = Modifier) {
    val fraction = (value.coerceIn(1, 180) / 180f).coerceIn(0.08f, 1f)
    Column(modifier = modifier) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, color = Color(0xFF9CA3AF), fontSize = 9.5.sp, fontFamily = FontFamily.Monospace)
            Text(value.toString(), color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(2.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0x33FFFFFF))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(5.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(color)
            )
        }
    }
}

fun elementalTypeColor(typeName: String): Color = when (typeName.trim().lowercase(Locale.US)) {
    "fire" -> Color(0xFFF97316)
    "water" -> Color(0xFF38BDF8)
    "electric" -> Color(0xFFFACC15)
    "grass" -> Color(0xFF4ADE80)
    "psychic" -> Color(0xFFF472B6)
    "dragon" -> Color(0xFF818CF8)
    "ghost" -> Color(0xFFA855F7)
    "steel" -> Color(0xFF94A3B8)
    "dark" -> Color(0xFF64748B)
    "ice" -> Color(0xFF67E8F9)
    "fighting" -> Color(0xFFEF4444)
    "fairy" -> Color(0xFFFB7185)
    "poison" -> Color(0xFFC084FC)
    "ground", "rock" -> Color(0xFFD97706)
    else -> Color(0xFFA8A29E)
}
