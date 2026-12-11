package com.wannlabs.emma.files

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.provider.Settings
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.Locale

enum class FileCategory(val label: String) {
    DOWNLOADS("Downloads"),
    IMAGES("Images"),
    VIDEOS("Videos"),
    AUDIO("Audio"),
    DOCUMENTS("Documents"),
    APKS("APKs & Zip"),
    RECENT("Recent")
}

enum class FileSortOrder(val label: String) {
    NAME_ASC("Name A–Z"),
    DATE_DESC("Newest"),
    SIZE_DESC("Largest"),
    TYPE("Type")
}

data class FileEntry(
    val name: String,
    val path: String,
    val contentUri: Uri? = null,
    val isDirectory: Boolean = false,
    val sizeBytes: Long = 0L,
    val lastModifiedMs: Long = 0L,
    val mimeType: String = "application/octet-stream",
    val childCount: Int = 0
)

data class StorageOverview(
    val totalBytes: Long,
    val freeBytes: Long,
    val usedBytes: Long,
    val hasAllFilesAccess: Boolean
) {
    val usedFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Pure, unit-testable file classification, sorting, filtering, breadcrumb, and formatting helpers.
 */
object FilesHelper {

    private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "heif", "avif", "svg")
    private val VIDEO_EXTS = setOf("mp4", "mkv", "mov", "webm", "avi", "3gp", "m4v")
    private val AUDIO_EXTS = setOf("mp3", "m4a", "wav", "ogg", "flac", "aac", "opus", "amr")
    private val DOC_EXTS = setOf(
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "odt", "ods", "odp",
        "txt", "md", "csv", "json", "xml", "yaml", "yml", "log", "html", "htm", "rtf",
        "kt", "java", "ts", "tsx", "js", "py", "sh", "sql", "gradle", "kts"
    )
    private val ARCHIVE_APK_EXTS = setOf("apk", "xapk", "apks", "zip", "tar", "gz", "tgz", "7z", "rar")
    private val TEXT_PREVIEW_EXTS = setOf(
        "txt", "md", "json", "xml", "yaml", "yml", "csv", "log", "html", "htm", "css",
        "js", "ts", "tsx", "kt", "java", "py", "sh", "sql", "ini", "conf", "properties", "env", "toml"
    )

    fun extensionOf(name: String): String =
        name.substringAfterLast('.', "").lowercase(Locale.US)

    fun guessMimeType(name: String): String {
        val ext = extensionOf(name)
        if (ext.isBlank()) return "application/octet-stream"
        return when (ext) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "heic", "heif" -> "image/heic"
            "svg" -> "image/svg+xml"
            "mp4" -> "video/mp4"
            "mkv" -> "video/x-matroska"
            "mov" -> "video/quicktime"
            "webm" -> "video/webm"
            "mp3" -> "audio/mpeg"
            "m4a" -> "audio/mp4"
            "wav" -> "audio/wav"
            "ogg" -> "audio/ogg"
            "pdf" -> "application/pdf"
            "apk" -> "application/vnd.android.package-archive"
            "zip" -> "application/zip"
            "json" -> "application/json"
            "txt", "md", "log", "kt", "java", "ts", "js", "py", "sh" -> "text/plain"
            "csv" -> "text/csv"
            "html", "htm" -> "text/html"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            else -> runCatching { MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) }.getOrNull()
                ?: "application/octet-stream"
        }
    }

    fun isTextPreviewable(name: String, mimeType: String): Boolean =
        mimeType.startsWith("text/", ignoreCase = true) ||
            mimeType.equals("application/json", ignoreCase = true) ||
            extensionOf(name) in TEXT_PREVIEW_EXTS

    fun isImage(name: String, mimeType: String): Boolean =
        mimeType.startsWith("image/", ignoreCase = true) || extensionOf(name) in IMAGE_EXTS

    fun classifyCategory(name: String, mimeType: String): FileCategory? {
        val ext = extensionOf(name)
        val mime = mimeType.lowercase(Locale.US)
        return when {
            mime.startsWith("image/") || ext in IMAGE_EXTS -> FileCategory.IMAGES
            mime.startsWith("video/") || ext in VIDEO_EXTS -> FileCategory.VIDEOS
            mime.startsWith("audio/") || ext in AUDIO_EXTS -> FileCategory.AUDIO
            ext in ARCHIVE_APK_EXTS || mime == "application/vnd.android.package-archive" || mime == "application/zip" -> FileCategory.APKS
            ext in DOC_EXTS || mime == "application/pdf" || mime.startsWith("text/") -> FileCategory.DOCUMENTS
            else -> null
        }
    }

    fun sortEntries(entries: List<FileEntry>, sortOrder: FileSortOrder): List<FileEntry> {
        val cmp = when (sortOrder) {
            FileSortOrder.NAME_ASC -> compareBy<FileEntry>({ !it.isDirectory }, { it.name.lowercase(Locale.US) })
            FileSortOrder.DATE_DESC -> compareBy<FileEntry>({ !it.isDirectory }, { -it.lastModifiedMs }, { it.name.lowercase(Locale.US) })
            FileSortOrder.SIZE_DESC -> compareBy<FileEntry>({ !it.isDirectory }, { -it.sizeBytes }, { it.name.lowercase(Locale.US) })
            FileSortOrder.TYPE -> compareBy<FileEntry>({ !it.isDirectory }, { extensionOf(it.name) }, { it.name.lowercase(Locale.US) })
        }
        return entries.sortedWith(cmp)
    }

    fun filterEntries(entries: List<FileEntry>, query: String, showHidden: Boolean): List<FileEntry> {
        val q = query.trim().lowercase(Locale.US)
        return entries.filter { e ->
            if (!showHidden && e.name.startsWith(".")) return@filter false
            if (q.isEmpty()) return@filter true
            e.name.lowercase(Locale.US).contains(q) || e.mimeType.lowercase(Locale.US).contains(q)
        }
    }

    fun buildBreadcrumbs(rootPath: String, currentPath: String): List<Pair<String, String>> {
        val cleanRoot = rootPath.trimEnd('/')
        val cleanCur = currentPath.trimEnd('/')
        val crumbs = mutableListOf("Internal" to cleanRoot)
        if (cleanCur == cleanRoot || !cleanCur.startsWith("$cleanRoot/")) return crumbs
        val rel = cleanCur.removePrefix("$cleanRoot/")
        var running = cleanRoot
        for (segment in rel.split('/').filter { it.isNotBlank() }) {
            running = "$running/$segment"
            crumbs.add(segment to running)
        }
        return crumbs
    }

    fun sanitizeNewName(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || trimmed == "." || trimmed == "..") return null
        if (trimmed.contains('/') || trimmed.contains('\\') || trimmed.contains('\u0000')) return null
        return trimmed.take(180)
    }

    fun formatFileSize(bytes: Long): String {
        val b = bytes.coerceAtLeast(0L)
        return when {
            b >= 1_073_741_824L -> String.format(Locale.US, "%.2f GB", b / 1_073_741_824.0)
            b >= 1_048_576L -> String.format(Locale.US, "%.1f MB", b / 1_048_576.0)
            b >= 1_024L -> String.format(Locale.US, "%.0f KB", b / 1_024.0)
            else -> "$b B"
        }
    }

    fun resolveUniqueTarget(destDir: File, originalName: String): File {
        var candidate = File(destDir, originalName)
        if (!candidate.exists()) return candidate
        val dot = originalName.lastIndexOf('.')
        val base = if (dot > 0) originalName.substring(0, dot) else originalName
        val ext = if (dot > 0) originalName.substring(dot) else ""
        var counter = 1
        while (candidate.exists() && counter < 500) {
            candidate = File(destDir, "$base ($counter)$ext")
            counter++
        }
        return candidate
    }
}

/**
 * Full Android internal storage + MediaStore file repository powering Emma Files.
 */
class FilesRepository(private val context: Context) {

    fun internalRoot(): File = Environment.getExternalStorageDirectory()

    fun hasAllFilesAccess(): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }

    fun createManageAllFilesIntent(): Intent =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.parse("package:${context.packageName}")
            )
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
        }

    fun getStorageOverview(): StorageOverview {
        return runCatching {
            val stat = StatFs(internalRoot().absolutePath)
            val total = stat.totalBytes
            val free = stat.availableBytes
            StorageOverview(
                totalBytes = total,
                freeBytes = free,
                usedBytes = (total - free).coerceAtLeast(0L),
                hasAllFilesAccess = hasAllFilesAccess()
            )
        }.getOrElse {
            StorageOverview(0L, 0L, 0L, hasAllFilesAccess())
        }
    }

    suspend fun listDirectory(
        dir: File,
        showHidden: Boolean = false,
        sortOrder: FileSortOrder = FileSortOrder.NAME_ASC
    ): List<FileEntry> = withContext(Dispatchers.IO) {
        val raw = runCatching { dir.listFiles()?.toList().orEmpty() }.getOrDefault(emptyList())
        val mapped = raw.mapNotNull { f ->
            if (!showHidden && f.name.startsWith(".")) return@mapNotNull null
            val isDir = f.isDirectory
            val count = if (isDir) runCatching { f.list()?.size ?: 0 }.getOrDefault(0) else 0
            FileEntry(
                name = f.name,
                path = f.absolutePath,
                contentUri = null,
                isDirectory = isDir,
                sizeBytes = if (isDir) 0L else f.length(),
                lastModifiedMs = f.lastModified(),
                mimeType = if (isDir) "inode/directory" else FilesHelper.guessMimeType(f.name),
                childCount = count
            )
        }
        FilesHelper.sortEntries(mapped, sortOrder)
    }

    suspend fun loadCategory(
        category: FileCategory,
        sortOrder: FileSortOrder = FileSortOrder.DATE_DESC,
        limit: Int = 250
    ): List<FileEntry> = withContext(Dispatchers.IO) {
        val entries = when (category) {
            FileCategory.IMAGES -> queryMediaStore(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*", limit)
            FileCategory.VIDEOS -> queryMediaStore(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "video/*", limit)
            FileCategory.AUDIO -> queryMediaStore(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, "audio/*", limit)
            FileCategory.DOWNLOADS -> {
                val dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                val fromDisk = scanDirectoryRecursive(dlDir, maxDepth = 2, maxFiles = limit)
                if (fromDisk.isNotEmpty() || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                    fromDisk
                } else {
                    queryMediaStore(MediaStore.Downloads.EXTERNAL_CONTENT_URI, "*/*", limit)
                }
            }
            FileCategory.DOCUMENTS -> {
                val fromDisk = scanByCategory(FileCategory.DOCUMENTS, limit)
                if (fromDisk.isNotEmpty()) fromDisk
                else queryMediaStoreFiles(FileCategory.DOCUMENTS, limit)
            }
            FileCategory.APKS -> {
                val fromDisk = scanByCategory(FileCategory.APKS, limit)
                if (fromDisk.isNotEmpty()) fromDisk
                else queryMediaStoreFiles(FileCategory.APKS, limit)
            }
            FileCategory.RECENT -> {
                val combined = mutableListOf<FileEntry>()
                combined.addAll(queryMediaStore(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*", 60))
                combined.addAll(queryMediaStore(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, "video/*", 30))
                val dlDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                combined.addAll(scanDirectoryRecursive(dlDir, maxDepth = 2, maxFiles = 60))
                combined.distinctBy { it.path.ifBlank { it.contentUri?.toString().orEmpty() } }
            }
        }
        FilesHelper.sortEntries(entries, sortOrder).take(limit)
    }

    suspend fun searchInternalStorage(
        root: File,
        query: String,
        showHidden: Boolean = false,
        maxResults: Int = 150
    ): List<FileEntry> = withContext(Dispatchers.IO) {
        val q = query.trim().lowercase(Locale.US)
        if (q.isEmpty()) return@withContext emptyList()
        val found = mutableListOf<FileEntry>()
        val stack = ArrayDeque<Pair<File, Int>>()
        stack.add(root to 0)
        while (stack.isNotEmpty() && found.size < maxResults) {
            val (dir, depth) = stack.removeFirst()
            if (depth > 5) continue
            val children = runCatching { dir.listFiles() }.getOrNull() ?: continue
            for (child in children) {
                if (found.size >= maxResults) break
                val name = child.name
                if (!showHidden && name.startsWith(".")) continue
                if (depth == 0 && name.equals("Android", ignoreCase = true)) continue
                if (name.lowercase(Locale.US).contains(q)) {
                    found.add(
                        FileEntry(
                            name = name,
                            path = child.absolutePath,
                            isDirectory = child.isDirectory,
                            sizeBytes = if (child.isDirectory) 0L else child.length(),
                            lastModifiedMs = child.lastModified(),
                            mimeType = if (child.isDirectory) "inode/directory" else FilesHelper.guessMimeType(name)
                        )
                    )
                }
                if (child.isDirectory) {
                    stack.add(child to (depth + 1))
                }
            }
        }
        FilesHelper.sortEntries(found, FileSortOrder.DATE_DESC)
    }

    suspend fun createFolder(parent: File, rawName: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = FilesHelper.sanitizeNewName(rawName) ?: error("Invalid folder name")
            val target = File(parent, clean)
            if (target.exists()) error("A file or folder named '$clean' already exists")
            if (!target.mkdirs()) error("Couldn't create folder (grant All Files Access first)")
            target
        }
    }

    suspend fun renameEntry(file: File, rawNewName: String): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = FilesHelper.sanitizeNewName(rawNewName) ?: error("Invalid name")
            val parent = file.parentFile ?: error("Cannot rename root directory")
            val dest = File(parent, clean)
            if (dest.exists()) error("'$clean' already exists")
            if (!file.renameTo(dest)) error("Couldn't rename item")
            dest
        }
    }

    suspend fun deleteEntries(entries: List<FileEntry>): Int = withContext(Dispatchers.IO) {
        var deleted = 0
        for (entry in entries) {
            val ok = if (entry.path.isNotBlank() && File(entry.path).exists()) {
                runCatching { File(entry.path).deleteRecursively() }.getOrDefault(false)
            } else if (entry.contentUri != null) {
                runCatching { context.contentResolver.delete(entry.contentUri, null, null) > 0 }.getOrDefault(false)
            } else {
                false
            }
            if (ok) deleted++
        }
        deleted
    }

    suspend fun copyOrMoveEntries(sources: List<FileEntry>, destDir: File, move: Boolean): Int = withContext(Dispatchers.IO) {
        if (!destDir.exists() || !destDir.isDirectory) return@withContext 0
        var count = 0
        for (entry in sources) {
            if (entry.path.isBlank()) continue
            val src = File(entry.path)
            if (!src.exists()) continue
            if (src.isDirectory && destDir.absolutePath.startsWith(src.absolutePath)) continue
            val target = FilesHelper.resolveUniqueTarget(destDir, src.name)
            val ok = runCatching {
                if (move) {
                    if (src.renameTo(target)) {
                        true
                    } else {
                        src.copyRecursively(target, overwrite = false) && src.deleteRecursively()
                    }
                } else {
                    src.copyRecursively(target, overwrite = false)
                }
            }.getOrDefault(false)
            if (ok) count++
        }
        count
    }

    suspend fun computeSha256(entry: FileEntry): String? = withContext(Dispatchers.IO) {
        runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            val stream = when {
                entry.path.isNotBlank() && File(entry.path).isFile -> File(entry.path).inputStream()
                entry.contentUri != null -> context.contentResolver.openInputStream(entry.contentUri)
                else -> null
            } ?: return@withContext null
            stream.use { input ->
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    digest.update(buf, 0, n)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }
        }.getOrNull()
    }

    suspend fun readTextPreview(entry: FileEntry, maxBytes: Int = 65_536): String? = withContext(Dispatchers.IO) {
        runCatching {
            val stream = when {
                entry.path.isNotBlank() && File(entry.path).isFile -> File(entry.path).inputStream()
                entry.contentUri != null -> context.contentResolver.openInputStream(entry.contentUri)
                else -> null
            } ?: return@withContext null
            stream.use { input ->
                val buf = ByteArray(maxBytes)
                val read = input.read(buf)
                if (read <= 0) "" else String(buf, 0, read, Charsets.UTF_8)
            }
        }.getOrNull()
    }

    fun shareUriFor(entry: FileEntry): Uri? {
        if (entry.contentUri != null) return entry.contentUri
        if (entry.path.isBlank()) return null
        val file = File(entry.path)
        if (!file.exists() || file.isDirectory) return null
        return runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrNull()
    }

    private fun scanByCategory(target: FileCategory, maxFiles: Int): List<FileEntry> {
        val root = internalRoot()
        val roots = listOf(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
            root
        ).distinctBy { it.absolutePath }
        val result = mutableListOf<FileEntry>()
        val seen = HashSet<String>()
        for (dir in roots) {
            if (result.size >= maxFiles) break
            val maxDepth = if (dir == root) 2 else 4
            for (entry in scanDirectoryRecursive(dir, maxDepth, maxFiles - result.size)) {
                if (seen.add(entry.path) && FilesHelper.classifyCategory(entry.name, entry.mimeType) == target) {
                    result.add(entry)
                }
            }
        }
        return result
    }

    private fun scanDirectoryRecursive(dir: File, maxDepth: Int, maxFiles: Int): List<FileEntry> {
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        val out = mutableListOf<FileEntry>()
        val queue = ArrayDeque<Pair<File, Int>>()
        queue.add(dir to 0)
        while (queue.isNotEmpty() && out.size < maxFiles) {
            val (cur, depth) = queue.removeFirst()
            if (depth > maxDepth) continue
            val children = runCatching { cur.listFiles() }.getOrNull() ?: continue
            for (f in children) {
                if (out.size >= maxFiles) break
                if (f.name.startsWith(".")) continue
                if (f.isDirectory) {
                    if (depth == 0 && f.name.equals("Android", ignoreCase = true)) continue
                    queue.add(f to (depth + 1))
                } else {
                    out.add(
                        FileEntry(
                            name = f.name,
                            path = f.absolutePath,
                            isDirectory = false,
                            sizeBytes = f.length(),
                            lastModifiedMs = f.lastModified(),
                            mimeType = FilesHelper.guessMimeType(f.name)
                        )
                    )
                }
            }
        }
        return out
    }

    private fun queryMediaStore(collection: Uri, fallbackMime: String, limit: Int): List<FileEntry> {
        val out = mutableListOf<FileEntry>()
        val proj = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.DATA
        )
        runCatching {
            context.contentResolver.query(
                collection,
                proj,
                null,
                null,
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
            )?.use { c ->
                val idIdx = c.getColumnIndex(MediaStore.MediaColumns._ID)
                val nameIdx = c.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeIdx = c.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val dateIdx = c.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val mimeIdx = c.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                val dataIdx = c.getColumnIndex(MediaStore.MediaColumns.DATA)
                while (c.moveToNext() && out.size < limit) {
                    val id = if (idIdx >= 0) c.getLong(idIdx) else continue
                    val name = if (nameIdx >= 0 && !c.isNull(nameIdx)) c.getString(nameIdx) else "file_$id"
                    val size = if (sizeIdx >= 0) c.getLong(sizeIdx) else 0L
                    val modSec = if (dateIdx >= 0) c.getLong(dateIdx) else 0L
                    val mime = if (mimeIdx >= 0 && !c.isNull(mimeIdx)) c.getString(mimeIdx) else fallbackMime
                    val dataPath = if (dataIdx >= 0 && !c.isNull(dataIdx)) c.getString(dataIdx) else ""
                    out.add(
                        FileEntry(
                            name = name,
                            path = dataPath,
                            contentUri = ContentUris.withAppendedId(collection, id),
                            isDirectory = false,
                            sizeBytes = size,
                            lastModifiedMs = modSec * 1000L,
                            mimeType = mime.ifBlank { FilesHelper.guessMimeType(name) }
                        )
                    )
                }
            }
        }
        return out
    }

    private fun queryMediaStoreFiles(category: FileCategory, limit: Int): List<FileEntry> {
        val collection = MediaStore.Files.getContentUri("external")
        val all = queryMediaStore(collection, "application/octet-stream", limit * 3)
        return all.filter { FilesHelper.classifyCategory(it.name, it.mimeType) == category }.take(limit)
    }
}
