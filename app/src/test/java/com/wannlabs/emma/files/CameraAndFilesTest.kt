package com.wannlabs.emma.files

import android.provider.MediaStore
import com.wannlabs.emma.camera.CameraCaptureMode
import com.wannlabs.emma.camera.CameraHelpers
import com.wannlabs.emma.camera.CameraIntentKind
import com.wannlabs.emma.camera.QrPayloadKind
import com.wannlabs.emma.launcher.InstalledLauncherApp
import com.wannlabs.emma.launcher.LauncherCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CameraAndFilesTest {

    @Test
    fun cameraIntentAndZoomHelpersWorkCorrectly() {
        assertEquals(CameraIntentKind.EXTERNAL_IMAGE_CAPTURE, CameraHelpers.resolveIntentKind(MediaStore.ACTION_IMAGE_CAPTURE))
        assertEquals(CameraIntentKind.EXTERNAL_VIDEO_CAPTURE, CameraHelpers.resolveIntentKind(MediaStore.ACTION_VIDEO_CAPTURE))
        assertEquals(CameraIntentKind.SECURE_LOCKSCREEN, CameraHelpers.resolveIntentKind(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE))
        assertEquals(CameraCaptureMode.VIDEO, CameraHelpers.initialModeForIntent(CameraIntentKind.VIDEO_CAMERA))
        assertEquals(CameraCaptureMode.PHOTO, CameraHelpers.initialModeForIntent(CameraIntentKind.STANDALONE))

        val stops = CameraHelpers.computeZoomStops(0.6f, 8.0f)
        assertEquals(listOf(0.6f, 1.0f, 2.0f, 5.0f), stops)
        assertEquals("0.6x", CameraHelpers.formatZoomLabel(0.6f))
        assertEquals("2x", CameraHelpers.formatZoomLabel(2.0f))

        assertEquals("00:09", CameraHelpers.formatRecordingDuration(9))
        assertEquals("02:15", CameraHelpers.formatRecordingDuration(135))
        assertEquals("1:01:05", CameraHelpers.formatRecordingDuration(3665))

        assertEquals(QrPayloadKind.URL, CameraHelpers.classifyQrPayload("https://wannlabs.com/downloads/"))
        assertEquals(QrPayloadKind.WIFI, CameraHelpers.classifyQrPayload("WIFI:T:WPA;S:Home;P:secret;;"))
        assertEquals(QrPayloadKind.PHONE, CameraHelpers.classifyQrPayload("tel:+14035551234"))
        assertEquals(QrPayloadKind.TEXT, CameraHelpers.classifyQrPayload("hello world"))
    }

    @Test
    fun filesClassificationSortingFilteringAndSafetyWork() {
        assertEquals("application/pdf", FilesHelper.guessMimeType("Proposal.PDF"))
        assertEquals("image/jpeg", FilesHelper.guessMimeType("IMG_2026.jpg"))
        assertEquals("application/vnd.android.package-archive", FilesHelper.guessMimeType("Wannlabs-Emma.apk"))

        assertEquals(FileCategory.IMAGES, FilesHelper.classifyCategory("pic.webp", "image/webp"))
        assertEquals(FileCategory.VIDEOS, FilesHelper.classifyCategory("clip.mp4", "video/mp4"))
        assertEquals(FileCategory.APKS, FilesHelper.classifyCategory("app.apk", "application/vnd.android.package-archive"))
        assertEquals(FileCategory.DOCUMENTS, FilesHelper.classifyCategory("notes.md", "text/plain"))
        assertTrue(FilesHelper.isTextPreviewable("config.json", "application/json"))
        assertFalse(FilesHelper.isTextPreviewable("photo.jpg", "image/jpeg"))

        val items = listOf(
            FileEntry(name = "zebra.pdf", path = "/s/zebra.pdf", isDirectory = false, sizeBytes = 400, lastModifiedMs = 100),
            FileEntry(name = "Documents", path = "/s/Documents", isDirectory = true, sizeBytes = 0, lastModifiedMs = 50),
            FileEntry(name = ".hidden", path = "/s/.hidden", isDirectory = false, sizeBytes = 10, lastModifiedMs = 300),
            FileEntry(name = "alpha.jpg", path = "/s/alpha.jpg", isDirectory = false, sizeBytes = 2000, lastModifiedMs = 200)
        )

        val sortedByName = FilesHelper.sortEntries(items, FileSortOrder.NAME_ASC)
        assertTrue(sortedByName.first().isDirectory)
        assertEquals("Documents", sortedByName.first().name)

        val sortedBySize = FilesHelper.sortEntries(items, FileSortOrder.SIZE_DESC)
        assertEquals("Documents", sortedBySize[0].name)
        assertEquals("alpha.jpg", sortedBySize[1].name)

        val visibleOnly = FilesHelper.filterEntries(items, query = "", showHidden = false)
        assertFalse(visibleOnly.any { it.name == ".hidden" })
        val queried = FilesHelper.filterEntries(items, query = "pdf", showHidden = false)
        assertEquals(1, queried.size)
        assertEquals("zebra.pdf", queried.first().name)

        val crumbs = FilesHelper.buildBreadcrumbs("/storage/emulated/0", "/storage/emulated/0/DCIM/Emma Camera")
        assertEquals(listOf("Internal", "DCIM", "Emma Camera"), crumbs.map { it.first })

        assertNull(FilesHelper.sanitizeNewName("../evil"))
        assertNull(FilesHelper.sanitizeNewName("a/b"))
        assertEquals("My Folder", FilesHelper.sanitizeNewName("  My Folder  "))
        assertEquals("1.5 MB", FilesHelper.formatFileSize(1_572_864L))

        val tmpDir = File(System.getProperty("java.io.tmpdir"), "emma-files-test-${System.nanoTime()}").apply { mkdirs() }
        try {
            File(tmpDir, "report.pdf").writeText("1")
            val unique = FilesHelper.resolveUniqueTarget(tmpDir, "report.pdf")
            assertEquals("report (1).pdf", unique.name)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun multiActivityEmmaLauncherKeysResolveIndependently() {
        val apps = listOf(
            InstalledLauncherApp("com.wannlabs.emma", "com.wannlabs.emma.MainActivity", "Emma"),
            InstalledLauncherApp("com.wannlabs.emma", "com.wannlabs.emma.camera.EmmaCameraActivity", "Emma Camera"),
            InstalledLauncherApp("com.wannlabs.emma", "com.wannlabs.emma.files.EmmaFilesActivity", "Emma Files"),
            InstalledLauncherApp("com.wannlabs.emma", "com.wannlabs.emma.dialer.EmmaDialerActivity", "Emma Phone"),
            InstalledLauncherApp("com.wannlabs.emma", "com.wannlabs.emma.messaging.EmmaMessagesActivity", "Emma Messages")
        )

        val camKey = apps[1].componentPinKey()
        val filesKey = apps[2].componentPinKey()
        assertEquals("cmp:com.wannlabs.emma/com.wannlabs.emma.camera.EmmaCameraActivity", camKey)
        assertEquals("cmp:com.wannlabs.emma/com.wannlabs.emma.files.EmmaFilesActivity", filesKey)

        assertEquals("Emma Camera", LauncherCatalog.findInstalledApp(apps, camKey)?.label)
        assertEquals("Emma Files", LauncherCatalog.findInstalledApp(apps, filesKey)?.label)
        assertEquals("Emma", LauncherCatalog.findInstalledApp(apps, "pkg:com.wannlabs.emma")?.label)
        assertEquals("Emma Camera", LauncherCatalog.labelForDockSlot(camKey, apps))
        assertEquals("Emma Files", LauncherCatalog.labelForDockSlot(filesKey, apps))
    }

    @Test
    fun cameraAndFilesAreDefaultLauncherHomeIconsWithSafeMigration() {
        assertTrue(LauncherCatalog.DEFAULT_PINNED_SHORTCUTS.contains("builtin:camera"))
        assertTrue(LauncherCatalog.DEFAULT_PINNED_SHORTCUTS.contains("builtin:files"))
        assertTrue(LauncherCatalog.DEFAULT_PINNED_SHORTCUTS.contains("builtin:settings"))
        assertEquals("Camera", LauncherCatalog.findBuiltinApp("builtin:camera")?.label)
        assertEquals("Files", LauncherCatalog.findBuiltinApp("builtin:files")?.label)
        assertEquals("Settings", LauncherCatalog.findBuiltinApp("builtin:settings")?.label)
        assertTrue(LauncherCatalog.filterBuiltinApps("files").any { it.key == "builtin:files" })
        assertTrue(LauncherCatalog.filterBuiltinApps("cam").any { it.key == "builtin:camera" })
        assertTrue(LauncherCatalog.filterBuiltinApps("wifi").any { it.key == "builtin:settings" })
        assertTrue(LauncherCatalog.filterBuiltinApps("nfc").any { it.key == "builtin:settings" })
        assertTrue(LauncherCatalog.filterBuiltinApps("bluetooth").any { it.key == "builtin:settings" })

        val existing = listOf("wl:mail", "wl:calendar", "wl:drive")
        val (migrated, didMigrate) = LauncherCatalog.ensureCoreBuiltinsPinned(existing, alreadyMigrated = false)
        assertTrue(didMigrate)
        assertEquals("builtin:camera", migrated[0])
        assertEquals("builtin:files", migrated[1])
        assertEquals("builtin:settings", migrated[2])
        assertTrue(migrated.contains("wl:mail"))

        // If user later unpins Camera/Files/Settings after migration, never force them back
        val (afterUnpin, didMigrateAgain) = LauncherCatalog.ensureCoreBuiltinsPinned(existing, alreadyMigrated = true)
        assertFalse(didMigrateAgain)
        assertEquals(existing, afterUnpin)
    }
}
