package com.wannlabs.emma.files

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.DriveFileMove
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.wannlabs.emma.MainActivity
import com.wannlabs.emma.assistant.ScreenContextHolder
import com.wannlabs.emma.assistant.SharedPayload
import com.wannlabs.emma.camera.EmmaCameraActivity
import com.wannlabs.emma.launcher.WannlabsAppActivity
import com.wannlabs.emma.ui.theme.EmmaColors
import com.wannlabs.emma.ui.theme.EmmaTheme
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class FilesScreenMode { HOME, DIRECTORY, CATEGORY, SEARCH }

private data class FileClipboard(
    val entries: List<FileEntry>,
    val move: Boolean
)

/**
 * Full Internal Storage File Manager Replacement ("Olvie Files"):
 * - Storage dashboard + All Files Access onboarding + MediaStore categories
 * - Full /storage/emulated/0 directory tree with breadcrumbs, sort, search & hidden files
 * - Multi-select batch Copy / Move / Delete / Share + New Folder + Rename + SHA-256 Details
 * - Built-in Image & Text/Code viewers, 1-tap Ask Emma AI, and 1-tap Wannlabs Drive launcher
 * - Supports Android ACTION_GET_CONTENT so other apps can pick files straight from Emma Files.
 */
class EmmaFilesActivity : ComponentActivity() {

    private var refreshNonce = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val repo = FilesRepository(this)
        val isPickMode = intent?.action == Intent.ACTION_GET_CONTENT
        val initialCategoryKey = intent?.getStringExtra(EXTRA_INITIAL_CATEGORY)
        val initialCategory = FileCategory.entries.firstOrNull { it.name.equals(initialCategoryKey, ignoreCase = true) }

        setContent {
            EmmaTheme {
                EmmaFilesScreen(
                    repo = repo,
                    isPickMode = isPickMode,
                    initialCategory = initialCategory,
                    externalRefreshNonce = refreshNonce.intValue,
                    onReturnPickedFile = { entry ->
                        val uri = repo.shareUriFor(entry)
                        if (uri != null) {
                            val res = Intent().apply {
                                data = uri
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            setResult(Activity.RESULT_OK, res)
                            finish()
                        } else {
                            Toast.makeText(this, "Cannot pick this item", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onOpenWannlabsDrive = {
                        WannlabsAppActivity.launch(this, "drive", "Wannlabs Drive", "https://drive.wannlabs.com/")
                    },
                    onOpenCamera = {
                        startActivity(
                            Intent(this, EmmaCameraActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    },
                    onAskEmma = { entry ->
                        val uri = repo.shareUriFor(entry)
                        ScreenContextHolder.setSharedPayload(
                            SharedPayload(
                                text = "Help me with this file (${entry.name}):",
                                uri = uri,
                                mimeType = entry.mimeType,
                                fileName = entry.name
                            )
                        )
                        startActivity(
                            Intent(this, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                putExtra(MainActivity.EXTRA_HAS_SHARED_PAYLOAD, true)
                            }
                        )
                    },
                    onFinish = {
                        if (isPickMode) setResult(Activity.RESULT_CANCELED)
                        finish()
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshNonce.intValue += 1
    }

    companion object {
        const val EXTRA_INITIAL_CATEGORY = "extra_initial_category"
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EmmaFilesScreen(
    repo: FilesRepository,
    isPickMode: Boolean,
    initialCategory: FileCategory?,
    externalRefreshNonce: Int,
    onReturnPickedFile: (FileEntry) -> Unit,
    onOpenWannlabsDrive: () -> Unit,
    onOpenCamera: () -> Unit,
    onAskEmma: (FileEntry) -> Unit,
    onFinish: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var screenMode by remember { mutableStateOf(if (initialCategory != null) FilesScreenMode.CATEGORY else FilesScreenMode.HOME) }
    var currentDir by remember { mutableStateOf(repo.internalRoot()) }
    var activeCategory by remember { mutableStateOf(initialCategory) }
    var sortOrder by remember { mutableStateOf(FileSortOrder.NAME_ASC) }
    var showHidden by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var localRefresh by remember { mutableIntStateOf(0) }

    var storageOverview by remember { mutableStateOf(repo.getStorageOverview()) }
    var entries by remember { mutableStateOf<List<FileEntry>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }

    var selectedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var clipboard by remember { mutableStateOf<FileClipboard?>(null) }

    // Dialog states
    var sortMenuOpen by remember { mutableStateOf(false) }
    var newFolderOpen by remember { mutableStateOf(false) }
    var newFolderDraft by remember { mutableStateOf("") }
    var renameTarget by remember { mutableStateOf<FileEntry?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var deleteTargets by remember { mutableStateOf<List<FileEntry>?>(null) }
    var detailsTarget by remember { mutableStateOf<FileEntry?>(null) }
    var detailsSha by remember { mutableStateOf<String?>(null) }
    var imagePreviewTarget by remember { mutableStateOf<FileEntry?>(null) }
    var textPreviewTarget by remember { mutableStateOf<Pair<FileEntry, String>?>(null) }

    val mediaPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        localRefresh += 1
    }

    LaunchedEffect(Unit) {
        if (!repo.hasAllFilesAccess()) {
            val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                arrayOf(
                    Manifest.permission.READ_MEDIA_IMAGES,
                    Manifest.permission.READ_MEDIA_VIDEO,
                    Manifest.permission.READ_MEDIA_AUDIO
                )
            } else {
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            val missing = perms.filter {
                ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
            }.toTypedArray()
            if (missing.isNotEmpty()) {
                mediaPermLauncher.launch(missing)
            }
        }
    }

    // Reload current view whenever mode, directory, sort, hidden, or refresh changes
    LaunchedEffect(screenMode, currentDir, activeCategory, sortOrder, showHidden, searchQuery, localRefresh, externalRefreshNonce) {
        storageOverview = repo.getStorageOverview()
        when (screenMode) {
            FilesScreenMode.HOME -> {
                entries = emptyList()
                loading = false
            }
            FilesScreenMode.DIRECTORY -> {
                loading = true
                val loaded = repo.listDirectory(currentDir, showHidden, sortOrder)
                entries = FilesHelper.filterEntries(loaded, searchQuery, showHidden)
                loading = false
            }
            FilesScreenMode.CATEGORY -> {
                val cat = activeCategory ?: FileCategory.RECENT
                loading = true
                val loaded = repo.loadCategory(cat, sortOrder)
                entries = FilesHelper.filterEntries(loaded, searchQuery, showHidden)
                loading = false
            }
            FilesScreenMode.SEARCH -> {
                if (searchQuery.trim().length < 2) {
                    entries = emptyList()
                    loading = false
                } else {
                    loading = true
                    entries = repo.searchInternalStorage(repo.internalRoot(), searchQuery, showHidden)
                    loading = false
                }
            }
        }
    }

    LaunchedEffect(detailsTarget) {
        detailsSha = null
        val target = detailsTarget ?: return@LaunchedEffect
        if (!target.isDirectory && target.sizeBytes <= 50L * 1024L * 1024L) {
            detailsSha = repo.computeSha256(target)
        }
    }

    fun openEntry(entry: FileEntry) {
        if (entry.isDirectory) {
            selectedPaths = emptySet()
            currentDir = File(entry.path)
            screenMode = FilesScreenMode.DIRECTORY
            searchQuery = ""
            return
        }
        if (isPickMode) {
            onReturnPickedFile(entry)
            return
        }
        if (FilesHelper.isImage(entry.name, entry.mimeType)) {
            imagePreviewTarget = entry
            return
        }
        if (FilesHelper.isTextPreviewable(entry.name, entry.mimeType) && entry.sizeBytes <= 512_000L) {
            scope.launch {
                val content = repo.readTextPreview(entry) ?: "(Unable to read file)"
                textPreviewTarget = entry to content
            }
            return
        }
        val uri = repo.shareUriFor(entry)
        if (uri == null) {
            Toast.makeText(context, "Cannot open ${entry.name}", Toast.LENGTH_SHORT).show()
            return
        }
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, entry.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(Intent.createChooser(viewIntent, "Open ${entry.name}")) }
            .onFailure { Toast.makeText(context, "No app installed for ${entry.mimeType}", Toast.LENGTH_SHORT).show() }
    }

    fun shareEntries(items: List<FileEntry>) {
        val uris = ArrayList(items.mapNotNull { repo.shareUriFor(it) })
        if (uris.isEmpty()) {
            Toast.makeText(context, "Select files (not folders) to share", Toast.LENGTH_SHORT).show()
            return
        }
        val shareIntent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = items.first().mimeType
                putExtra(Intent.EXTRA_STREAM, uris.first())
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        runCatching { context.startActivity(Intent.createChooser(shareIntent, "Share via")) }
    }

    fun handleBack() {
        when {
            selectedPaths.isNotEmpty() -> selectedPaths = emptySet()
            screenMode == FilesScreenMode.DIRECTORY && currentDir.absolutePath != repo.internalRoot().absolutePath -> {
                currentDir = currentDir.parentFile ?: repo.internalRoot()
            }
            screenMode != FilesScreenMode.HOME -> {
                screenMode = FilesScreenMode.HOME
                searchQuery = ""
            }
            else -> onFinish()
        }
    }

    BackHandler(enabled = true) { handleBack() }

    val selectedEntries = remember(entries, selectedPaths) {
        entries.filter { (it.path.ifBlank { it.contentUri?.toString().orEmpty() }) in selectedPaths }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = EmmaColors.Background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top App Bar (or Multi-Select Batch Action Bar)
            if (selectedPaths.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EmmaColors.Orange.copy(alpha = 0.22f))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { selectedPaths = emptySet() }) {
                        Icon(Icons.Rounded.Close, "Clear selection", tint = EmmaColors.TextPrimary)
                    }
                    Text(
                        text = "${selectedPaths.size} selected",
                        color = EmmaColors.TextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = {
                        clipboard = FileClipboard(selectedEntries, move = false)
                        selectedPaths = emptySet()
                        Toast.makeText(context, "Copied — open destination folder to paste", Toast.LENGTH_SHORT).show()
                    }) {
                        Icon(Icons.Rounded.ContentCopy, "Copy", tint = EmmaColors.Amber)
                    }
                    IconButton(onClick = {
                        clipboard = FileClipboard(selectedEntries, move = true)
                        selectedPaths = emptySet()
                        Toast.makeText(context, "Ready to move — open destination folder to paste", Toast.LENGTH_SHORT).show()
                    }) {
                        Icon(Icons.AutoMirrored.Rounded.DriveFileMove, "Move", tint = EmmaColors.Teal)
                    }
                    IconButton(onClick = { shareEntries(selectedEntries) }) {
                        Icon(Icons.Rounded.Share, "Share", tint = EmmaColors.TextPrimary)
                    }
                    IconButton(onClick = { deleteTargets = selectedEntries }) {
                        Icon(Icons.Rounded.Delete, "Delete", tint = EmmaColors.Danger)
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(EmmaColors.Surface)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { handleBack() }) {
                        Icon(
                            if (screenMode == FilesScreenMode.HOME) Icons.Rounded.Folder else Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = if (screenMode == FilesScreenMode.HOME) EmmaColors.Teal else EmmaColors.TextPrimary
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when (screenMode) {
                                FilesScreenMode.HOME -> if (isPickMode) "Choose File · Olvie Files" else "Olvie Files"
                                FilesScreenMode.DIRECTORY -> currentDir.name.ifBlank { "Internal Storage" }
                                FilesScreenMode.CATEGORY -> activeCategory?.label ?: "Files"
                                FilesScreenMode.SEARCH -> "Search Storage"
                            },
                            color = EmmaColors.TextPrimary,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (screenMode == FilesScreenMode.DIRECTORY) {
                            Text(
                                text = "${entries.size} items",
                                color = EmmaColors.TextSecondary,
                                fontSize = 11.5.sp
                            )
                        }
                    }

                    if (screenMode == FilesScreenMode.DIRECTORY) {
                        IconButton(onClick = {
                            newFolderDraft = ""
                            newFolderOpen = true
                        }) {
                            Icon(Icons.Rounded.CreateNewFolder, "New Folder", tint = EmmaColors.Teal)
                        }
                    }

                    if (screenMode != FilesScreenMode.HOME) {
                        IconButton(onClick = { showHidden = !showHidden }) {
                            Icon(
                                if (showHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                contentDescription = "Toggle hidden files",
                                tint = if (showHidden) EmmaColors.Amber else EmmaColors.TextSecondary
                            )
                        }
                        Box {
                            IconButton(onClick = { sortMenuOpen = true }) {
                                Icon(Icons.AutoMirrored.Rounded.Sort, "Sort", tint = EmmaColors.TextPrimary)
                            }
                            DropdownMenu(expanded = sortMenuOpen, onDismissRequest = { sortMenuOpen = false }) {
                                FileSortOrder.entries.forEach { ord ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = if (sortOrder == ord) "✓ ${ord.label}" else ord.label,
                                                fontWeight = if (sortOrder == ord) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        onClick = {
                                            sortOrder = ord
                                            sortMenuOpen = false
                                        }
                                    )
                                }
                            }
                        }
                    } else {
                        IconButton(onClick = {
                            screenMode = FilesScreenMode.SEARCH
                            searchQuery = ""
                        }) {
                            Icon(Icons.Rounded.Search, "Search files", tint = EmmaColors.Amber)
                        }
                    }
                }
            }

            // Clipboard Paste Banner (when copying/moving files into a directory)
            clipboard?.let { clip ->
                Surface(
                    color = EmmaColors.Teal.copy(alpha = 0.16f),
                    border = BorderStroke(1.dp, EmmaColors.Teal.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.ContentPaste, null, tint = EmmaColors.Teal, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "${clip.entries.size} item(s) ready to ${if (clip.move) "move" else "copy"}",
                            color = EmmaColors.TextPrimary,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        if (screenMode == FilesScreenMode.DIRECTORY) {
                            TextButton(onClick = {
                                scope.launch {
                                    val moved = repo.copyOrMoveEntries(clip.entries, currentDir, clip.move)
                                    clipboard = null
                                    localRefresh += 1
                                    Toast.makeText(
                                        context,
                                        "${if (clip.move) "Moved" else "Copied"} $moved item(s)",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }) {
                                Text("Paste Here", color = EmmaColors.Teal, fontWeight = FontWeight.Bold)
                            }
                        }
                        IconButton(onClick = { clipboard = null }, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Rounded.Close, "Cancel", tint = EmmaColors.TextSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Search Input Bar (when in Directory, Category, or Search mode)
            if (screenMode != FilesScreenMode.HOME) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = {
                        Text(
                            if (screenMode == FilesScreenMode.SEARCH) "Search all internal storage…" else "Filter in this view…",
                            color = EmmaColors.TextSecondary,
                            fontSize = 13.5.sp
                        )
                    },
                    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = EmmaColors.Amber) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(Icons.Rounded.Close, "Clear", tint = EmmaColors.TextSecondary)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = EmmaColors.Teal,
                        unfocusedBorderColor = EmmaColors.Border,
                        focusedContainerColor = EmmaColors.Surface,
                        unfocusedContainerColor = EmmaColors.Surface,
                        focusedTextColor = EmmaColors.TextPrimary,
                        unfocusedTextColor = EmmaColors.TextPrimary
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            // Directory Breadcrumb Trail
            if (screenMode == FilesScreenMode.DIRECTORY) {
                val crumbs = remember(currentDir) {
                    FilesHelper.buildBreadcrumbs(repo.internalRoot().absolutePath, currentDir.absolutePath)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    crumbs.forEachIndexed { idx, (label, path) ->
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = if (idx == crumbs.lastIndex) EmmaColors.Teal.copy(alpha = 0.2f) else EmmaColors.SurfaceElevated,
                            onClick = { currentDir = File(path) }
                        ) {
                            Text(
                                text = label,
                                color = if (idx == crumbs.lastIndex) EmmaColors.Teal else EmmaColors.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (idx == crumbs.lastIndex) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        if (idx < crumbs.lastIndex) {
                            Icon(Icons.Rounded.ChevronRight, null, tint = EmmaColors.TextSecondary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Main Body Content
            if (screenMode == FilesScreenMode.HOME) {
                EmmaFilesHomeDashboard(
                    storage = storageOverview,
                    onGrantAllFiles = { runCatching { context.startActivity(repo.createManageAllFilesIntent()) } },
                    onOpenCategory = { cat ->
                        activeCategory = cat
                        sortOrder = FileSortOrder.DATE_DESC
                        screenMode = FilesScreenMode.CATEGORY
                    },
                    onOpenDirectory = { dir ->
                        currentDir = dir
                        sortOrder = FileSortOrder.NAME_ASC
                        screenMode = FilesScreenMode.DIRECTORY
                    },
                    onOpenWannlabsDrive = onOpenWannlabsDrive,
                    onOpenCamera = onOpenCamera
                )
            } else if (loading) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = EmmaColors.Teal)
                }
            } else if (entries.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.FolderOpen, null, tint = EmmaColors.TextSecondary, modifier = Modifier.size(48.dp))
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = if (!storageOverview.hasAllFilesAccess && screenMode == FilesScreenMode.DIRECTORY) {
                                "Grant All Files Access to browse every folder"
                            } else if (screenMode == FilesScreenMode.SEARCH && searchQuery.trim().length < 2) {
                                "Type at least 2 characters to search internal storage"
                            } else {
                                "No files found here"
                            },
                            color = EmmaColors.TextSecondary,
                            fontSize = 13.5.sp
                        )
                        if (!storageOverview.hasAllFilesAccess && screenMode == FilesScreenMode.DIRECTORY) {
                            Spacer(Modifier.height(12.dp))
                            Button(
                                onClick = { runCatching { context.startActivity(repo.createManageAllFilesIntent()) } },
                                colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent)
                            ) {
                                Text("Grant All Files Access", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    items(entries, key = { it.path.ifBlank { it.contentUri?.toString() ?: it.name } }) { entry ->
                        val itemKey = entry.path.ifBlank { entry.contentUri?.toString().orEmpty() }
                        val selected = itemKey in selectedPaths
                        FileEntryRow(
                            entry = entry,
                            selected = selected,
                            onClick = {
                                if (selectedPaths.isNotEmpty()) {
                                    selectedPaths = if (selected) selectedPaths - itemKey else selectedPaths + itemKey
                                } else {
                                    openEntry(entry)
                                }
                            },
                            onLongClick = {
                                selectedPaths = if (selected) selectedPaths - itemKey else selectedPaths + itemKey
                            },
                            onShare = { shareEntries(listOf(entry)) },
                            onCopy = {
                                clipboard = FileClipboard(listOf(entry), move = false)
                                Toast.makeText(context, "Copied ${entry.name}", Toast.LENGTH_SHORT).show()
                            },
                            onMove = {
                                clipboard = FileClipboard(listOf(entry), move = true)
                                Toast.makeText(context, "Ready to move ${entry.name}", Toast.LENGTH_SHORT).show()
                            },
                            onRename = {
                                renameTarget = entry
                                renameDraft = entry.name
                            },
                            onDelete = { deleteTargets = listOf(entry) },
                            onDetails = { detailsTarget = entry },
                            onAskEmma = { onAskEmma(entry) }
                        )
                    }
                }
            }
        }
    }

    // New Folder Dialog
    if (newFolderOpen) {
        AlertDialog(
            onDismissRequest = { newFolderOpen = false },
            containerColor = EmmaColors.Surface,
            title = { Text("New Folder", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = newFolderDraft,
                    onValueChange = { newFolderDraft = it },
                    placeholder = { Text("Folder name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        repo.createFolder(currentDir, newFolderDraft)
                            .onSuccess {
                                newFolderOpen = false
                                localRefresh += 1
                            }
                            .onFailure { Toast.makeText(context, it.message ?: "Failed", Toast.LENGTH_SHORT).show() }
                    }
                }) {
                    Text("Create", color = EmmaColors.Teal, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { newFolderOpen = false }) { Text("Cancel", color = EmmaColors.TextSecondary) }
            }
        )
    }

    // Rename Dialog
    renameTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            containerColor = EmmaColors.Surface,
            title = { Text("Rename", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        repo.renameEntry(File(target.path), renameDraft)
                            .onSuccess {
                                renameTarget = null
                                localRefresh += 1
                            }
                            .onFailure { Toast.makeText(context, it.message ?: "Rename failed", Toast.LENGTH_SHORT).show() }
                    }
                }) {
                    Text("Rename", color = EmmaColors.Amber, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel", color = EmmaColors.TextSecondary) }
            }
        )
    }

    // Delete Confirmation Dialog
    deleteTargets?.let { targets ->
        AlertDialog(
            onDismissRequest = { deleteTargets = null },
            containerColor = EmmaColors.Surface,
            title = { Text("Delete ${targets.size} item(s)?", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = targets.take(3).joinToString("\n") { "• ${it.name}" } +
                        if (targets.size > 3) "\n…and ${targets.size - 3} more" else "",
                    color = EmmaColors.TextSecondary,
                    fontSize = 13.sp
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        val n = repo.deleteEntries(targets)
                        deleteTargets = null
                        selectedPaths = emptySet()
                        localRefresh += 1
                        Toast.makeText(context, "Deleted $n item(s)", Toast.LENGTH_SHORT).show()
                    }
                }) {
                    Text("Delete", color = EmmaColors.Danger, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTargets = null }) { Text("Cancel", color = EmmaColors.TextSecondary) }
            }
        )
    }

    // File Details & SHA-256 Dialog
    detailsTarget?.let { target ->
        val fmt = remember { SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.US) }
        AlertDialog(
            onDismissRequest = { detailsTarget = null },
            containerColor = EmmaColors.Surface,
            title = { Text(target.name, color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold, maxLines = 2) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Path: ${target.path.ifBlank { target.contentUri?.toString().orEmpty() }}", color = EmmaColors.TextSecondary, fontSize = 12.sp)
                    Text("Type: ${target.mimeType}", color = EmmaColors.TextSecondary, fontSize = 12.sp)
                    if (!target.isDirectory) {
                        Text("Size: ${FilesHelper.formatFileSize(target.sizeBytes)} (${target.sizeBytes} bytes)", color = EmmaColors.TextSecondary, fontSize = 12.sp)
                    } else {
                        Text("Contains: ${target.childCount} items", color = EmmaColors.TextSecondary, fontSize = 12.sp)
                    }
                    if (target.lastModifiedMs > 0L) {
                        Text("Modified: ${fmt.format(Date(target.lastModifiedMs))}", color = EmmaColors.TextSecondary, fontSize = 12.sp)
                    }
                    if (!target.isDirectory) {
                        Text(
                            text = "SHA-256: ${detailsSha ?: "computing…"}",
                            color = EmmaColors.Teal,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { detailsTarget = null }) { Text("Close", color = EmmaColors.Amber) }
            }
        )
    }

    // Fullscreen Built-in Image Viewer
    imagePreviewTarget?.let { entry ->
        val model: Any = entry.contentUri ?: File(entry.path)
        Dialog(
            onDismissRequest = { imagePreviewTarget = null },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
                AsyncImage(
                    model = model,
                    contentDescription = entry.name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(Color.Black.copy(alpha = 0.6f))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { imagePreviewTarget = null }) {
                        Icon(Icons.Rounded.Close, "Close", tint = Color.White)
                    }
                    Text(entry.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    IconButton(onClick = { onAskEmma(entry) }) {
                        Icon(Icons.Rounded.AutoAwesome, "Ask Olvie", tint = EmmaColors.Amber)
                    }
                    IconButton(onClick = { shareEntries(listOf(entry)) }) {
                        Icon(Icons.Rounded.Share, "Share", tint = Color.White)
                    }
                }
            }
        }
    }

    // Built-in Text / JSON / Code / Log Viewer
    textPreviewTarget?.let { (entry, textContent) ->
        Dialog(
            onDismissRequest = { textPreviewTarget = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = EmmaColors.Surface,
                border = BorderStroke(1.dp, EmmaColors.Border),
                modifier = Modifier.fillMaxWidth().padding(14.dp).heightIn(max = 640.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(entry.name, color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        IconButton(onClick = { onAskEmma(entry) }) {
                            Icon(Icons.Rounded.AutoAwesome, "Ask Olvie", tint = EmmaColors.Amber)
                        }
                        IconButton(onClick = { textPreviewTarget = null }) {
                            Icon(Icons.Rounded.Close, "Close", tint = EmmaColors.TextSecondary)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = textContent.ifEmpty { "(Empty file)" },
                        color = EmmaColors.TextPrimary,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 17.sp,
                        modifier = Modifier.weight(1f).verticalScroll(rememberScrollState())
                    )
                }
            }
        }
    }
}

@Composable
private fun EmmaFilesHomeDashboard(
    storage: StorageOverview,
    onGrantAllFiles: () -> Unit,
    onOpenCategory: (FileCategory) -> Unit,
    onOpenDirectory: (File) -> Unit,
    onOpenWannlabsDrive: () -> Unit,
    onOpenCamera: () -> Unit
) {
    val root = Environment.getExternalStorageDirectory()
    val categories = listOf(
        Triple(FileCategory.DOWNLOADS, Icons.Rounded.Download, Color(0xFF38BDF8)),
        Triple(FileCategory.IMAGES, Icons.Rounded.Image, Color(0xFFF472B6)),
        Triple(FileCategory.VIDEOS, Icons.Rounded.VideoFile, Color(0xFFA78BFA)),
        Triple(FileCategory.AUDIO, Icons.Rounded.AudioFile, Color(0xFF2DD4BF)),
        Triple(FileCategory.DOCUMENTS, Icons.Rounded.Description, Color(0xFF60A5FA)),
        Triple(FileCategory.APKS, Icons.Rounded.Android, Color(0xFF34D399)),
        Triple(FileCategory.RECENT, Icons.Rounded.History, EmmaColors.Amber)
    )

    LazyColumn(
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        // Storage Usage Card
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = EmmaColors.Surface,
                border = BorderStroke(1.dp, EmmaColors.Border),
                onClick = { onOpenDirectory(root) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.PhoneAndroid, null, tint = EmmaColors.Teal, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Internal Storage", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 15.5.sp)
                            Text(
                                text = "${FilesHelper.formatFileSize(storage.usedBytes)} used · ${FilesHelper.formatFileSize(storage.freeBytes)} free",
                                color = EmmaColors.TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                        Text("Browse →", color = EmmaColors.Teal, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { storage.usedFraction },
                        color = if (storage.usedFraction > 0.88f) EmmaColors.Danger else EmmaColors.Teal,
                        trackColor = EmmaColors.SurfaceElevated,
                        modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(999.dp))
                    )
                }
            }
        }

        // All Files Access Permission Banner
        if (!storage.hasAllFilesAccess) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = EmmaColors.Orange.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, EmmaColors.Orange.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Storage, null, tint = EmmaColors.Amber, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Enable Full Internal Storage", color = EmmaColors.TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                            Text("Allow All Files Access to rename, move, create folders & browse every directory.", color = EmmaColors.TextSecondary, fontSize = 11.5.sp)
                        }
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = onGrantAllFiles,
                            colors = ButtonDefaults.buttonColors(containerColor = EmmaColors.Orange, contentColor = EmmaColors.OnAccent),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Text("Allow", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        // Categories Grid
        item {
            Text("CATEGORIES", color = EmmaColors.Amber, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
            Spacer(Modifier.height(8.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                userScrollEnabled = false,
                modifier = Modifier.fillMaxWidth().height(256.dp)
            ) {
                items(categories) { (cat, icon, tint) ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = EmmaColors.Surface,
                        border = BorderStroke(1.dp, tint.copy(alpha = 0.35f)),
                        onClick = { onOpenCategory(cat) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(10.dp))
                            Text(cat.label, color = EmmaColors.TextPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // Quick Folders & Cloud Drive
        item {
            Text("FOLDERS & CLOUD", color = EmmaColors.Teal, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.7.sp)
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                QuickFolderRow(Icons.Rounded.PhoneAndroid, "Internal Storage", root.absolutePath, EmmaColors.Teal) {
                    onOpenDirectory(root)
                }
                QuickFolderRow(Icons.Rounded.Download, "Downloads", "Saved downloads & APKs", Color(0xFF38BDF8)) {
                    onOpenDirectory(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS))
                }
                QuickFolderRow(Icons.Rounded.CameraAlt, "Olvie Camera & DCIM", "Photos and videos", EmmaColors.Amber) {
                    val emmaPics = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Olvie Camera")
                    onOpenDirectory(if (emmaPics.exists()) emmaPics else Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM))
                }
                QuickFolderRow(Icons.Rounded.Description, "Documents", "PDFs, notes & spreadsheets", Color(0xFF60A5FA)) {
                    onOpenDirectory(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS))
                }
                QuickFolderRow(Icons.Rounded.Cloud, "Wannlabs Drive (Cloud)", "Open your encrypted Wannlabs cloud files", Color(0xFF38BDF8)) {
                    onOpenWannlabsDrive()
                }
                OutlinedButton(
                    onClick = onOpenCamera,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, EmmaColors.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.CameraAlt, null, tint = EmmaColors.Amber, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Open Olvie Camera", color = EmmaColors.TextPrimary, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun QuickFolderRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = EmmaColors.Surface,
        border = BorderStroke(1.dp, EmmaColors.BorderSubtle),
        onClick = onClick,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(10.dp)).background(tint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, null, tint = tint, modifier = Modifier.size(20.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(title, color = EmmaColors.TextPrimary, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                Text(subtitle, color = EmmaColors.TextSecondary, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Rounded.ChevronRight, null, tint = EmmaColors.TextSecondary)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileEntryRow(
    entry: FileEntry,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    onDetails: () -> Unit,
    onAskEmma: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val dateFmt = remember { SimpleDateFormat("MMM d", Locale.US) }

    val (icon, tint) = when {
        entry.isDirectory -> Icons.Rounded.Folder to EmmaColors.Amber
        entry.mimeType.startsWith("image/") -> Icons.Rounded.Image to Color(0xFFF472B6)
        entry.mimeType.startsWith("video/") -> Icons.Rounded.VideoFile to Color(0xFFA78BFA)
        entry.mimeType.startsWith("audio/") -> Icons.Rounded.AudioFile to EmmaColors.Teal
        entry.mimeType == "application/pdf" -> Icons.Rounded.PictureAsPdf to Color(0xFFF87171)
        entry.name.endsWith(".apk", ignoreCase = true) -> Icons.Rounded.Android to Color(0xFF34D399)
        else -> Icons.AutoMirrored.Rounded.InsertDriveFile to Color(0xFF94A3B8)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) EmmaColors.Orange.copy(alpha = 0.2f) else EmmaColors.Surface,
        border = BorderStroke(1.dp, if (selected) EmmaColors.Orange else EmmaColors.BorderSubtle),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(tint.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Icon(Icons.Rounded.CheckCircle, "Selected", tint = EmmaColors.Orange, modifier = Modifier.size(24.dp))
                } else if (!entry.isDirectory && FilesHelper.isImage(entry.name, entry.mimeType)) {
                    AsyncImage(
                        model = entry.contentUri ?: File(entry.path),
                        contentDescription = entry.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.name,
                    color = EmmaColors.TextPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = if (entry.isDirectory) {
                    "${entry.childCount} items"
                } else {
                    val dateStr = if (entry.lastModifiedMs > 0L) " · ${dateFmt.format(Date(entry.lastModifiedMs))}" else ""
                    "${FilesHelper.formatFileSize(entry.sizeBytes)}$dateStr"
                }
                Text(meta, color = EmmaColors.TextSecondary, fontSize = 11.5.sp, maxLines = 1)
            }
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.MoreVert, "Actions", tint = EmmaColors.TextSecondary, modifier = Modifier.size(19.dp))
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    if (!entry.isDirectory) {
                        DropdownMenuItem(
                            text = { Text("Ask Olvie AI") },
                            leadingIcon = { Icon(Icons.Rounded.AutoAwesome, null, tint = EmmaColors.Amber) },
                            onClick = { menuOpen = false; onAskEmma() }
                        )
                        DropdownMenuItem(
                            text = { Text("Share") },
                            leadingIcon = { Icon(Icons.Rounded.Share, null) },
                            onClick = { menuOpen = false; onShare() }
                        )
                    }
                    if (entry.path.isNotBlank()) {
                        DropdownMenuItem(
                            text = { Text("Copy") },
                            leadingIcon = { Icon(Icons.Rounded.ContentCopy, null) },
                            onClick = { menuOpen = false; onCopy() }
                        )
                        DropdownMenuItem(
                            text = { Text("Move") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.DriveFileMove, null) },
                            onClick = { menuOpen = false; onMove() }
                        )
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                            onClick = { menuOpen = false; onRename() }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Details & SHA-256") },
                        leadingIcon = { Icon(Icons.Rounded.Info, null) },
                        onClick = { menuOpen = false; onDetails() }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete", color = EmmaColors.Danger) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = EmmaColors.Danger) },
                        onClick = { menuOpen = false; onDelete() }
                    )
                }
            }
        }
    }
}
