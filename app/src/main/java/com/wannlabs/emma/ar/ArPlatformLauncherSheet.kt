package com.wannlabs.emma.ar

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.ui.theme.EmmaColors
import java.util.Locale

/**
 * Olvie AR Mini-App Platform Hub:
 * - Tab 0: Installed AR Lenses + "Create a new AR Mini-App with Olvie" live AI SDK generator
 * - Tab 1: Lens Store (one-tap install T.A.C.S., A.E.G.I.S., Card Forge, NutriScan)
 * - Tab 2: My MonsterDex Collection (all real-world creatures/cards/items caught in AR)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArPlatformLauncherSheet(
    state: ArPlatformUiState,
    initialTab: Int = 0,
    onSelectLens: (String) -> Unit,
    onInstallStarter: (CustomLensManifest) -> Unit,
    onRemoveLens: (String) -> Unit,
    onBuildLensWithEmma: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    var ideaInput by remember { mutableStateOf("") }
    val installedIds = remember(state.installedLenses) { state.installedLenses.map { it.id }.toSet() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = EmmaColors.Surface,
        contentColor = EmmaColors.TextPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            Text(
                text = "Olvie AR Lens Platform",
                color = EmmaColors.TextPrimary,
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = "Modular AR mini-apps for Android XR Glasses & Phone Simulator",
                color = EmmaColors.TextSecondary,
                fontSize = 12.sp
            )

            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf(
                    "My Lenses (${state.installedLenses.size})",
                    "Lens Store",
                    "MonsterDex (${state.caughtPokedex.size})"
                ).forEachIndexed { idx, label ->
                    val active = selectedTab == idx
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (active) EmmaColors.Orange else EmmaColors.SurfaceElevated,
                        onClick = { selectedTab = idx },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = label,
                            color = if (active) EmmaColors.OnAccent else EmmaColors.TextPrimary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            when (selectedTab) {
                0 -> {
                    // Build a Brand-New AR Lens with Emma AI
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = EmmaColors.SurfaceElevated,
                        border = BorderStroke(1.dp, EmmaColors.Orange.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = EmmaColors.Amber, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Create a new AR Mini-App with Olvie",
                                    color = EmmaColors.Amber,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            OutlinedTextField(
                                value = ideaInput,
                                onValueChange = { ideaInput = it },
                                placeholder = {
                                    Text(
                                        "e.g. Mech armor scanner, Sneaker legit check, Guitar chord HUD…",
                                        fontSize = 12.sp
                                    )
                                },
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = EmmaColors.Orange,
                                    unfocusedBorderColor = EmmaColors.BorderSubtle,
                                    focusedTextColor = EmmaColors.TextPrimary,
                                    unfocusedTextColor = EmmaColors.TextPrimary
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(Modifier.height(8.dp))
                            Button(
                                onClick = {
                                    if (ideaInput.isNotBlank()) {
                                        onBuildLensWithEmma(ideaInput)
                                        ideaInput = ""
                                        onDismiss()
                                    }
                                },
                                enabled = !state.isGeneratingLens && ideaInput.isNotBlank(),
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = EmmaColors.Orange,
                                    contentColor = EmmaColors.OnAccent
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                if (state.isGeneratingLens) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = EmmaColors.OnAccent)
                                    Spacer(Modifier.width(8.dp))
                                    Text("Building Lens…", fontWeight = FontWeight.Bold)
                                } else {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Generate & Launch AR Lens", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.height(270.dp)
                    ) {
                        items(state.installedLenses, key = { it.id }) { lens ->
                            val selected = lens.id == state.activeLensId
                            val accent = parseHexColorOrDefault(lens.accentHex)
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (selected) accent.copy(alpha = 0.16f) else EmmaColors.SurfaceElevated,
                                border = BorderStroke(1.dp, if (selected) accent else EmmaColors.BorderSubtle),
                                onClick = {
                                    onSelectLens(lens.id)
                                    onDismiss()
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(lens.iconGlyph, fontSize = 22.sp)
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = lens.name,
                                            color = EmmaColors.TextPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = lens.tagline,
                                            color = EmmaColors.TextSecondary,
                                            fontSize = 11.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (!lens.builtIn) {
                                        IconButton(onClick = { onRemoveLens(lens.id) }) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove", tint = EmmaColors.TextSecondary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    val catalog = remember { ArLensRegistry.catalogStarterLenses() }
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.height(360.dp)
                    ) {
                        items(catalog, key = { it.id }) { starter ->
                            val installed = starter.id in installedIds
                            val accent = parseHexColorOrDefault(starter.accentHex)
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = EmmaColors.SurfaceElevated,
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(starter.iconGlyph, fontSize = 24.sp)
                                    Spacer(Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(starter.name, color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text(starter.tagline, color = EmmaColors.TextSecondary, fontSize = 11.5.sp)
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Button(
                                        onClick = {
                                            if (installed) onSelectLens(starter.id) else onInstallStarter(starter)
                                            onDismiss()
                                        },
                                        shape = RoundedCornerShape(999.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (installed) EmmaColors.Teal else accent,
                                            contentColor = Color(0xFF0A0D10)
                                        )
                                    ) {
                                        Text(if (installed) "Open" else "Install", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    if (state.caughtPokedex.isEmpty()) {
                        Text(
                            text = "No specimens caught yet! Switch to MonsterDex AR, scan anything around you, and tap CATCH.",
                            color = EmmaColors.TextSecondary,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(vertical = 28.dp)
                        )
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.height(360.dp)
                        ) {
                            items(state.caughtPokedex, key = { it.id }) { mon ->
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = EmmaColors.SurfaceElevated,
                                    border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "#%04d %s".format(Locale.US, mon.dexNumber, mon.name),
                                                color = EmmaColors.TextPrimary,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp
                                            )
                                            Text(
                                                text = mon.types.joinToString(" / "),
                                                color = EmmaColors.Amber,
                                                fontSize = 11.sp,
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            text = "HP ${mon.hp} · ATK ${mon.atk} · DEF ${mon.def} · SPD ${mon.spd} · ${mon.rarity}",
                                            color = EmmaColors.Teal,
                                            fontSize = 11.sp,
                                            fontFamily = FontFamily.Monospace
                                        )
                                        Spacer(Modifier.height(3.dp))
                                        Text(
                                            text = mon.entryText,
                                            color = EmmaColors.TextSecondary,
                                            fontSize = 11.5.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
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
