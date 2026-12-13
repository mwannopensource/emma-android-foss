package com.wannlabs.emma.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.wannlabs.emma.ui.theme.EmmaColors

/**
 * Full Wannlabs Apps Hub allowing the user to open any Wannlabs app right inside Emma
 * (Docs, Slides, Sheets, Image, Photo Lab, Vector, PDF, Drive, Builder, Design, Video, Audio, CAD, Forms, Mail, Calendar)
 * or immediately ask Emma to create with that app.
 */
@Composable
fun WannlabsAppsDialog(
    onOpenApp: (WannlabsAppInfo) -> Unit,
    onOpenPrivateBrowser: () -> Unit,
    onOpenCamera: () -> Unit = {},
    onOpenFiles: () -> Unit = {},
    onCreateWithEmma: (WannlabsAppInfo) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            shape = RoundedCornerShape(24.dp),
            color = EmmaColors.Surface,
            border = BorderStroke(1.dp, EmmaColors.Border)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Apps, contentDescription = null, tint = EmmaColors.Amber)
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Wannlabs Apps",
                            color = EmmaColors.TextPrimary,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Open any app or tap Create to have Olvie build it",
                            color = EmmaColors.TextSecondary,
                            fontSize = 12.sp
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "Close", tint = EmmaColors.TextSecondary)
                    }
                }

                Spacer(Modifier.height(10.dp))

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = EmmaColors.Teal.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.35f)),
                    onClick = onOpenPrivateBrowser,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = EmmaColors.Teal,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Private Secure Browser",
                                color = EmmaColors.TextPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "No fingerprinting or trackers for external sites",
                                color = EmmaColors.Teal,
                                fontSize = 11.5.sp
                            )
                        }
                        Icon(
                            Icons.Rounded.OpenInNew,
                            contentDescription = null,
                            tint = EmmaColors.Teal,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = EmmaColors.Orange.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, EmmaColors.Orange.copy(alpha = 0.4f)),
                        onClick = onOpenCamera,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.CameraAlt, null, tint = EmmaColors.Amber, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(7.dp))
                            Column {
                                Text("Olvie Camera", color = EmmaColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                Text("Photo, Video, QR", color = EmmaColors.Amber, fontSize = 10.5.sp)
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = EmmaColors.Teal.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.4f)),
                        onClick = onOpenFiles,
                        modifier = Modifier.weight(1f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Folder, null, tint = EmmaColors.Teal, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(7.dp))
                            Column {
                                Text("Olvie Files", color = EmmaColors.TextPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                                Text("Device Explorer", color = EmmaColors.Teal, fontSize = 10.5.sp)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(12.dp))

                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    contentPadding = PaddingValues(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.height(420.dp)
                ) {
                    items(WannlabsAppsCatalog.ALL_APPS, key = { it.key }) { app ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = EmmaColors.SurfaceElevated,
                            border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
                            onClick = { onOpenApp(app) }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = app.category.uppercase(),
                                    color = EmmaColors.Amber,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = app.name.removePrefix("Wannlabs "),
                                    color = EmmaColors.TextPrimary,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = app.subtitle,
                                    color = EmmaColors.TextSecondary,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = EmmaColors.Orange.copy(alpha = 0.2f),
                                        onClick = { onCreateWithEmma(app) }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(Icons.Rounded.AutoAwesome, null, tint = EmmaColors.Amber, modifier = Modifier.size(12.dp))
                                            Spacer(Modifier.width(3.dp))
                                            Text("Ask", color = EmmaColors.Amber, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = EmmaColors.Surface,
                                        onClick = { onOpenApp(app) }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("Open", color = EmmaColors.TextPrimary, fontSize = 11.sp)
                                            Spacer(Modifier.width(2.dp))
                                            Icon(Icons.Rounded.OpenInNew, null, tint = EmmaColors.TextSecondary, modifier = Modifier.size(11.dp))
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
}
