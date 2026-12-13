package com.wannlabs.emma.launcher

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wannlabs.emma.ui.components.WannlabsAppInfo
import com.wannlabs.emma.ui.theme.EmmaColors

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun LauncherAppDrawer(
    installedApps: List<InstalledLauncherApp>,
    pinnedKeys: List<String>,
    onLaunchBuiltin: (String) -> Unit,
    onLaunchWannlabs: (WannlabsAppInfo) -> Unit,
    onLaunchAndroid: (InstalledLauncherApp) -> Unit,
    onTogglePin: (String) -> Unit,
    onOpenAppInfo: (String) -> Unit,
    onUninstallApp: (String) -> Unit,
    onClose: () -> Unit
) {
    var search by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf("ALL") } // ALL, WANNLABS, ANDROID
    var menuBuiltin by remember { mutableStateOf<BuiltinLauncherApp?>(null) }
    var menuWannlabs by remember { mutableStateOf<WannlabsAppInfo?>(null) }
    var menuAndroid by remember { mutableStateOf<InstalledLauncherApp?>(null) }

    val filteredBuiltins = remember(search) { LauncherCatalog.filterBuiltinApps(search) }
    val filteredWannlabs = remember(search) { LauncherCatalog.filterWannlabs(search) }
    val filteredAndroid = remember(search, installedApps) { LauncherCatalog.filterInstalledApps(installedApps, search) }

    Surface(
        color = EmmaColors.Background.copy(alpha = 0.96f),
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Search Wannlabs & phone apps…", color = EmmaColors.TextSecondary, fontSize = 14.sp) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = EmmaColors.Amber) },
                    trailingIcon = {
                        if (search.isNotEmpty()) {
                            IconButton(onClick = { search = "" }) {
                                Icon(Icons.Rounded.Close, "Clear", tint = EmmaColors.TextSecondary)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(24.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = EmmaColors.Orange,
                        unfocusedBorderColor = EmmaColors.Border,
                        focusedContainerColor = EmmaColors.Surface,
                        unfocusedContainerColor = EmmaColors.Surface,
                        focusedTextColor = EmmaColors.TextPrimary,
                        unfocusedTextColor = EmmaColors.TextPrimary
                    ),
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, "Close drawer", tint = EmmaColors.TextPrimary)
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    "ALL" to "All Apps",
                    "WANNLABS" to "Wannlabs (${filteredWannlabs.size})",
                    "ANDROID" to "Phone (${filteredAndroid.size})"
                ).forEach { (key, label) ->
                    val selected = tab == key
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = if (selected) EmmaColors.Orange.copy(alpha = 0.22f) else EmmaColors.SurfaceElevated,
                        border = BorderStroke(1.dp, if (selected) EmmaColors.Orange else EmmaColors.BorderSubtle),
                        onClick = { tab = key }
                    ) {
                        Text(
                            text = label,
                            color = if (selected) EmmaColors.Amber else EmmaColors.TextSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                contentPadding = PaddingValues(bottom = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.weight(1f)
            ) {
                if ((tab == "ALL" || tab == "WANNLABS") && filteredBuiltins.isNotEmpty()) {
                    item(span = { GridItemSpan(4) }) {
                        Text(
                            text = "EMMA APPS (CAMERA, FILES, PHONE & MORE)",
                            color = EmmaColors.Teal,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.7.sp
                        )
                    }
                    items(filteredBuiltins, key = { "bi_${it.key}" }) { app ->
                        BuiltinAppTile(
                            app = app,
                            pinned = pinnedKeys.contains(app.key),
                            onClick = { onLaunchBuiltin(app.key) },
                            onLongClick = { menuBuiltin = app }
                        )
                    }
                }

                if ((tab == "ALL" || tab == "WANNLABS") && filteredWannlabs.isNotEmpty()) {
                    item(span = { GridItemSpan(4) }) {
                        Text(
                            text = "WANNLABS SUITE (LONG-PRESS TO PIN TO HOME)",
                            color = EmmaColors.Amber,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.7.sp,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    items(filteredWannlabs, key = { "wl_${it.key}" }) { app ->
                        WannlabsAppTile(
                            app = app,
                            pinned = pinnedKeys.contains("wl:${app.key}"),
                            onClick = { onLaunchWannlabs(app) },
                            onLongClick = { menuWannlabs = app }
                        )
                    }
                }

                if ((tab == "ALL" || tab == "ANDROID") && filteredAndroid.isNotEmpty()) {
                    item(span = { GridItemSpan(4) }) {
                        Text(
                            text = "INSTALLED APPS",
                            color = EmmaColors.TextSecondary,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.7.sp,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                    items(filteredAndroid, key = { "and_${it.packageName}_${it.activityName}" }) { app ->
                        AndroidAppTile(
                            app = app,
                            onClick = { onLaunchAndroid(app) },
                            onLongClick = { menuAndroid = app }
                        )
                    }
                }
            }
        }
    }

    menuBuiltin?.let { app ->
        val isPinned = pinnedKeys.contains(app.key)
        AlertDialog(
            onDismissRequest = { menuBuiltin = null },
            containerColor = EmmaColors.Surface,
            title = { Text("Olvie ${app.label}", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = { Text(app.subtitle, color = EmmaColors.TextSecondary, fontSize = 13.sp) },
            confirmButton = {
                TextButton(onClick = {
                    onTogglePin(app.key)
                    menuBuiltin = null
                }) {
                    Icon(Icons.Rounded.PushPin, null, tint = EmmaColors.Amber, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isPinned) "Unpin from Home" else "Pin to Home", color = EmmaColors.Amber)
                }
            },
            dismissButton = {
                TextButton(onClick = { menuBuiltin = null }) {
                    Text("Close", color = EmmaColors.TextSecondary)
                }
            }
        )
    }

    menuWannlabs?.let { app ->
        val pinKey = "wl:${app.key}"
        val isPinned = pinnedKeys.contains(pinKey)
        AlertDialog(
            onDismissRequest = { menuWannlabs = null },
            containerColor = EmmaColors.Surface,
            title = { Text(app.name, color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = { Text(app.subtitle, color = EmmaColors.TextSecondary, fontSize = 13.sp) },
            confirmButton = {
                TextButton(onClick = {
                    onTogglePin(pinKey)
                    menuWannlabs = null
                }) {
                    Icon(Icons.Rounded.PushPin, null, tint = EmmaColors.Amber, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (isPinned) "Unpin from Home" else "Pin to Home", color = EmmaColors.Amber)
                }
            },
            dismissButton = {
                TextButton(onClick = { menuWannlabs = null }) {
                    Text("Close", color = EmmaColors.TextSecondary)
                }
            }
        )
    }

    menuAndroid?.let { app ->
        val pinKey = app.componentPinKey()
        val isPinned = pinnedKeys.contains(pinKey)
        AlertDialog(
            onDismissRequest = { menuAndroid = null },
            containerColor = EmmaColors.Surface,
            title = { Text(app.label, color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = EmmaColors.SurfaceElevated,
                        onClick = {
                            onTogglePin(pinKey)
                            menuAndroid = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.PushPin, null, tint = EmmaColors.Amber, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(if (isPinned) "Unpin from Home Screen" else "Pin to Home Screen", color = EmmaColors.TextPrimary)
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = EmmaColors.SurfaceElevated,
                        onClick = {
                            onOpenAppInfo(app.packageName)
                            menuAndroid = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Info, null, tint = EmmaColors.Teal, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("App Info", color = EmmaColors.TextPrimary)
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = EmmaColors.Danger.copy(alpha = 0.14f),
                        onClick = {
                            onUninstallApp(app.packageName)
                            menuAndroid = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.DeleteOutline, null, tint = EmmaColors.Danger, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(10.dp))
                            Text("Uninstall", color = EmmaColors.Danger)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { menuAndroid = null }) {
                    Text("Done", color = EmmaColors.TextSecondary)
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BuiltinAppTile(
    app: BuiltinLauncherApp,
    pinned: Boolean = false,
    iconSizeDp: Int = 54,
    iconShapeKey: String = "rounded",
    showLabel: Boolean = true,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {}
) {
    val shape = remember(iconShapeKey) { LauncherCatalog.iconShapeForKey(iconShapeKey) }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(vertical = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(iconSizeDp.dp)
                .clip(shape)
                .background(EmmaColors.Surface.copy(alpha = 0.94f))
                .padding(1.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = shape,
                color = app.accent.copy(alpha = 0.22f),
                border = BorderStroke(1.2.dp, app.accent.copy(alpha = 0.65f)),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(app.icon, contentDescription = app.label, tint = app.accent, modifier = Modifier.size((iconSizeDp * 0.5f).dp))
                }
            }
        }
        if (showLabel) {
            Spacer(Modifier.height(5.dp))
            Text(
                text = app.label,
                color = EmmaColors.TextPrimary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WannlabsAppTile(
    app: WannlabsAppInfo,
    pinned: Boolean = false,
    iconSizeDp: Int = 54,
    iconShapeKey: String = "rounded",
    showLabel: Boolean = true,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {}
) {
    val visual = remember(app.key) { LauncherCatalog.visualForWannlabs(app.key) }
    val shape = remember(iconShapeKey) { LauncherCatalog.iconShapeForKey(iconShapeKey) }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(vertical = 4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(iconSizeDp.dp)
                .clip(shape)
                .background(EmmaColors.Surface.copy(alpha = 0.92f))
                .padding(1.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = shape,
                color = visual.accent.copy(alpha = 0.18f),
                border = BorderStroke(1.dp, visual.accent.copy(alpha = 0.55f)),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(visual.icon, contentDescription = app.name, tint = visual.accent, modifier = Modifier.size((iconSizeDp * 0.48f).dp))
                }
            }
        }
        if (showLabel) {
            Spacer(Modifier.height(5.dp))
            Text(
                text = app.name.removePrefix("Wannlabs "),
                color = EmmaColors.TextPrimary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AndroidAppTile(
    app: InstalledLauncherApp,
    iconSizeDp: Int = 52,
    iconShapeKey: String = "rounded",
    showLabel: Boolean = true,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {}
) {
    val shape = remember(iconShapeKey) { LauncherCatalog.iconShapeForKey(iconShapeKey) }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(vertical = 4.dp)
    ) {
        if (app.icon != null) {
            Image(
                bitmap = app.icon,
                contentDescription = app.label,
                modifier = Modifier
                    .size(iconSizeDp.dp)
                    .clip(shape)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(iconSizeDp.dp)
                    .clip(shape)
                    .background(EmmaColors.SurfaceElevated),
                contentAlignment = Alignment.Center
            ) {
                Text(app.label.take(1).uppercase(), color = EmmaColors.Amber, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
        }
        if (showLabel) {
            Spacer(Modifier.height(5.dp))
            Text(
                text = app.label,
                color = EmmaColors.TextPrimary,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
