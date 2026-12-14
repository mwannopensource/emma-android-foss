package com.wannlabs.emma.launcher

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Article
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.automirrored.rounded.Message
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.DesignServices
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Mail
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Slideshow
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.ViewInAr
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.wannlabs.emma.ui.components.WannlabsAppInfo
import com.wannlabs.emma.ui.components.WannlabsAppsCatalog
import com.wannlabs.emma.ui.theme.EmmaColors

data class InstalledLauncherApp(
    val packageName: String,
    val activityName: String,
    val label: String,
    val icon: ImageBitmap? = null
) {
    /** Unique key per launcher activity so multi-activity packages (like Emma, Camera, Files) never collide. */
    fun componentPinKey(): String = "cmp:$packageName/$activityName"
}

data class WannlabsAppVisual(
    val icon: ImageVector,
    val accent: Color
)

data class BuiltinLauncherApp(
    val key: String,
    val label: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color
)

/**
 * Pure launcher helpers for shortcut pinning, filtering, and Wannlabs App visual styling.
 */
object LauncherCatalog {

    val DEFAULT_PINNED_SHORTCUTS: List<String> = listOf(
        "builtin:camera",
        "builtin:files",
        "builtin:settings",
        "builtin:store",
        "wl:mail",
        "wl:calendar",
        "wl:drive",
        "wl:docs",
        "wl:sheets",
        "wl:ppt",
        "wl:imagewin",
        "wl:build"
    )

    val BUILTIN_HOME_APPS: List<BuiltinLauncherApp> = listOf(
        BuiltinLauncherApp("builtin:camera", "Camera", "Photo, HD Video, QR & Vision AI", Icons.Rounded.CameraAlt, Color(0xFFFF7A3D)),
        BuiltinLauncherApp("builtin:files", "Files", "Internal storage & media manager", Icons.Rounded.Folder, Color(0xFF38BDF8)),
        BuiltinLauncherApp("builtin:settings", "Settings", "Wi-Fi, Bluetooth, NFC, Sound & Phone", Icons.Rounded.Settings, Color(0xFF94A3B8)),
        BuiltinLauncherApp("builtin:store", "Wannamia Store", "Open App Store, 3rd-party stores & OS OTA", Icons.Rounded.Storefront, Color(0xFFFF7A3D)),
        BuiltinLauncherApp("builtin:phone", "Phone", "Dialer & Olvie Call Screening", Icons.Rounded.Call, Color(0xFF34D399)),
        BuiltinLauncherApp("builtin:messages", "Messages", "SMS, MMS & smart replies", Icons.AutoMirrored.Rounded.Message, Color(0xFF2DD4BF)),
        BuiltinLauncherApp("builtin:emma", "Olvie AI", "Chat, voice & assistant", Icons.Rounded.AutoAwesome, Color(0xFFFFA54C)),
        BuiltinLauncherApp("builtin:search", "Search", "AI, Private Web & device search", Icons.Rounded.Search, Color(0xFFFBBF24)),
        BuiltinLauncherApp("builtin:browser", "Browser", "Multi-tab anti-fingerprint browser, reader & console", Icons.Rounded.Shield, Color(0xFF60A5FA)),
        BuiltinLauncherApp("builtin:netguard", "NetGuard", "Tailscale-safe live network monitor & app blocker", Icons.Rounded.Security, Color(0xFF2DD4BF))
    )

    fun findBuiltinApp(key: String): BuiltinLauncherApp? =
        BUILTIN_HOME_APPS.firstOrNull { it.key.equals(key, ignoreCase = true) }

    fun filterBuiltinApps(query: String): List<BuiltinLauncherApp> {
        val q = query.trim().lowercase()
        if (q.isBlank()) return BUILTIN_HOME_APPS
        val qCompact = q.replace("-", "").replace(" ", "")
        return BUILTIN_HOME_APPS.filter {
            val hay = "${it.label} ${it.subtitle} ${it.key}".lowercase()
            hay.contains(q) || hay.replace("-", "").replace(" ", "").contains(qCompact)
        }
    }

    /**
     * One-time upgrade migration so existing users automatically get Camera & Files icons
     * pinned on their Emma Home Screen while preserving any future explicit unpins.
     */
    fun ensureCoreBuiltinsPinned(current: List<String>, alreadyMigrated: Boolean): Pair<List<String>, Boolean> {
        if (alreadyMigrated) return current to false
        val additions = listOf("builtin:camera", "builtin:files", "builtin:settings").filterNot { it in current }
        if (additions.isEmpty()) return current to true
        return (additions + current).distinct().take(24) to true
    }

    fun visualForWannlabs(key: String): WannlabsAppVisual = when (key.lowercase()) {
        "mail" -> WannlabsAppVisual(Icons.Rounded.Mail, Color(0xFFFF7A3D))
        "calendar" -> WannlabsAppVisual(Icons.Rounded.CalendarMonth, Color(0xFF2DD4BF))
        "drive" -> WannlabsAppVisual(Icons.Rounded.Cloud, Color(0xFF38BDF8))
        "docs" -> WannlabsAppVisual(Icons.AutoMirrored.Rounded.Article, Color(0xFF60A5FA))
        "sheets" -> WannlabsAppVisual(Icons.Rounded.GridOn, Color(0xFF34D399))
        "ppt" -> WannlabsAppVisual(Icons.Rounded.Slideshow, Color(0xFFFB923C))
        "pdf" -> WannlabsAppVisual(Icons.Rounded.PictureAsPdf, Color(0xFFF87171))
        "imagewin" -> WannlabsAppVisual(Icons.Rounded.Image, Color(0xFFF472B6))
        "light" -> WannlabsAppVisual(Icons.Rounded.AutoFixHigh, Color(0xFFFBBF24))
        "vector" -> WannlabsAppVisual(Icons.Rounded.Draw, Color(0xFFA78BFA))
        "fig" -> WannlabsAppVisual(Icons.Rounded.DesignServices, Color(0xFFE879F9))
        "design" -> WannlabsAppVisual(Icons.Rounded.Dashboard, Color(0xFFFB7185))
        "build" -> WannlabsAppVisual(Icons.Rounded.Code, Color(0xFFFFA54C))
        "film" -> WannlabsAppVisual(Icons.Rounded.Movie, Color(0xFF818CF8))
        "effects" -> WannlabsAppVisual(Icons.Rounded.Brush, Color(0xFFC084FC))
        "sound" -> WannlabsAppVisual(Icons.Rounded.GraphicEq, Color(0xFF2DD4BF))
        "cad" -> WannlabsAppVisual(Icons.Rounded.ViewInAr, Color(0xFF22D3EE))
        "forms" -> WannlabsAppVisual(Icons.AutoMirrored.Rounded.Assignment, Color(0xFF4ADE80))
        else -> WannlabsAppVisual(Icons.Rounded.Dashboard, Color(0xFFFFA54C))
    }

    fun togglePinnedKey(current: List<String>, key: String, maxPinned: Int = 20): List<String> {
        val clean = key.trim()
        if (clean.isBlank()) return current
        return if (current.contains(clean)) {
            current.filterNot { it == clean }
        } else {
            (current + clean).distinct().take(maxPinned)
        }
    }

    fun findWannlabsApp(key: String): WannlabsAppInfo? =
        WannlabsAppsCatalog.ALL_APPS.firstOrNull { it.key.equals(key, ignoreCase = true) }

    fun filterWannlabs(query: String): List<WannlabsAppInfo> {
        val q = query.trim().lowercase()
        if (q.isBlank()) return WannlabsAppsCatalog.ALL_APPS
        return WannlabsAppsCatalog.ALL_APPS.filter {
            it.name.lowercase().contains(q) ||
                it.subtitle.lowercase().contains(q) ||
                it.category.lowercase().contains(q) ||
                it.key.lowercase().contains(q)
        }
    }

    fun filterInstalledApps(apps: List<InstalledLauncherApp>, query: String): List<InstalledLauncherApp> {
        val q = query.trim().lowercase()
        if (q.isBlank()) return apps
        return apps.filter {
            it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q)
        }
    }

    fun accentColorForTheme(themeKey: String): Color = when (themeKey.lowercase()) {
        "teal" -> EmmaColors.Teal
        "gold" -> Color(0xFFFBBF24)
        "coral" -> EmmaColors.Coral
        "violet" -> Color(0xFFA78BFA)
        else -> EmmaColors.Amber
    }

    fun iconShapeForKey(shapeKey: String): Shape = when (shapeKey.lowercase()) {
        "circle" -> CircleShape
        "squircle" -> RoundedCornerShape(22.dp)
        else -> RoundedCornerShape(16.dp)
    }

    val BUILTIN_DOCK_OPTIONS: List<Pair<String, String>> = listOf(
        "builtin:phone" to "Olvie Phone",
        "builtin:messages" to "Olvie Messages",
        "builtin:emma" to "Olvie AI",
        "builtin:camera" to "Olvie Camera",
        "builtin:files" to "Olvie Files",
        "builtin:settings" to "Olvie Settings",
        "builtin:store" to "Wannamia Store",
        "builtin:browser" to "Olvie Browser",
        "builtin:netguard" to "Olvie NetGuard",
        "builtin:apps" to "All Apps Drawer",
        "builtin:search" to "Olvie Search"
    )

    fun findInstalledApp(apps: List<InstalledLauncherApp>, slotOrPinKey: String): InstalledLauncherApp? = when {
        slotOrPinKey.startsWith("cmp:") -> {
            val raw = slotOrPinKey.removePrefix("cmp:")
            val slash = raw.indexOf('/')
            if (slash <= 0) {
                apps.firstOrNull { it.packageName == raw }
            } else {
                val pkg = raw.substring(0, slash)
                val act = raw.substring(slash + 1)
                apps.firstOrNull { it.packageName == pkg && it.activityName == act }
                    ?: apps.firstOrNull { it.packageName == pkg && it.activityName.endsWith(act) }
            }
        }
        slotOrPinKey.startsWith("pkg:") -> {
            val pkg = slotOrPinKey.removePrefix("pkg:")
            apps.firstOrNull { it.packageName == pkg && it.activityName.endsWith(".MainActivity") }
                ?: apps.firstOrNull { it.packageName == pkg }
        }
        else -> null
    }

    fun labelForDockSlot(slotKey: String, installedApps: List<InstalledLauncherApp> = emptyList()): String = when {
        slotKey.startsWith("builtin:") -> BUILTIN_DOCK_OPTIONS.firstOrNull { it.first == slotKey }?.second ?: "App"
        slotKey.startsWith("wl:") -> findWannlabsApp(slotKey.removePrefix("wl:"))?.name?.removePrefix("Wannlabs ") ?: "Wannlabs"
        slotKey.startsWith("cmp:") -> {
            findInstalledApp(installedApps, slotKey)?.label
                ?: slotKey.removePrefix("cmp:").substringAfterLast('.').ifBlank { "App" }
        }
        slotKey.startsWith("pkg:") -> {
            val pkg = slotKey.removePrefix("pkg:")
            findInstalledApp(installedApps, slotKey)?.label ?: pkg.substringAfterLast('.')
        }
        else -> "App"
    }
}
